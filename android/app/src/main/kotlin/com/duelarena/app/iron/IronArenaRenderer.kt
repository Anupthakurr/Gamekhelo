package com.duelarena.app.iron

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.duelarena.app.R
import com.duelarena.core.IronAttackKind
import com.duelarena.core.IronEngine
import com.duelarena.core.IronEvent
import com.duelarena.core.IronEventKind
import com.duelarena.core.IronFighterState
import com.duelarena.core.IronMatchState
import com.duelarena.core.IronMode
import com.duelarena.core.IronPhase
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class IronTouchZone(
    val id: String,
    val label: String,
    val sub: String = "",
    val cx: Float,
    val cy: Float,
    val r: Float,
    val rect: RectF? = null,
    val color: Int = 0xFFFFF1D4.toInt(),
    val enabled: Boolean = true,
)

/**
 * Hardware-accelerated `android.graphics.Canvas` renderer for Iron Circuit (`iron`).
 * Renders the foundry backdrop, hanging ladles, sun shafts, molten edges, drifting embers,
 * articulated fighters via [IronRigRenderer], pooled impact sparks/callouts, top HUD,
 * and ergonomic multi-touch button controls (`>= 48 dp` minimum touch targets).
 */
class IronArenaRenderer(context: Context) {
    private val appContext = context.applicationContext
    private val density = appContext.resources.displayMetrics.density

    private val displayTypeface: Typeface =
        ResourcesCompat.getFont(appContext, R.font.duel_condensed) ?: Typeface.DEFAULT_BOLD
    private val textTypeface: Typeface =
        ResourcesCompat.getFont(appContext, R.font.duel_text) ?: Typeface.SANS_SERIF
    private val boldTypeface: Typeface =
        ResourcesCompat.getFont(appContext, R.font.duel_bold) ?: Typeface.DEFAULT_BOLD

    private val rig = IronRigRenderer(displayTypeface)

    private val foundryBitmap: Bitmap? = runCatching {
        BitmapFactory.decodeResource(appContext.resources, R.drawable.iron_foundry)
    }.getOrNull()

    // Cached dimension-dependent shaders & backdrop crop
    private var cachedW = -1
    private var cachedH = -1
    private val backdropSrcRect = Rect()
    private val backdropDstRect = RectF()
    private var topScrimShader: LinearGradient? = null
    private var deckGradient: LinearGradient? = null
    private var leftMoltenShader: RadialGradient? = null
    private var rightMoltenShader: RadialGradient? = null
    private var cachedFloorY = 0f

    // Reusable Canvas paints/paths (zero per-frame allocations)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = displayTypeface
        textAlign = Paint.Align.CENTER
    }
    private val bodyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = boldTypeface
        textAlign = Paint.Align.CENTER
    }
    private val scratchPath = Path()
    private val scratchRect = RectF()

    // Pre-allocated drifting foundry embers (matches 45 particles in iron/arena.js)
    private val emberCount = 45
    private val emberX = FloatArray(emberCount)
    private val emberY = FloatArray(emberCount)
    private val emberVx = FloatArray(emberCount)
    private val emberVy = FloatArray(emberCount)
    private val emberSize = FloatArray(emberCount)
    private val emberAlpha = FloatArray(emberCount)
    private val emberWarm = BooleanArray(emberCount)

    // Pre-allocated impact starburst & spark pools (fixed size, zero GC churn)
    private class BurstFx {
        var active = false
        var x = 0f
        var y = 0f
        var age = 0
        var maxAge = 20
        var kind = IronEventKind.HIT
        var dir = 1
        var color = 0xFFFF6E38.toInt()
        var radius = 48f
        var label = ""
    }

    private val burstPool = Array(14) { BurstFx() }
    private val sparkCount = 62
    private val sparkActive = BooleanArray(sparkCount)
    private val sparkX = FloatArray(sparkCount)
    private val sparkY = FloatArray(sparkCount)
    private val sparkVx = FloatArray(sparkCount)
    private val sparkVy = FloatArray(sparkCount)
    private val sparkLife = FloatArray(sparkCount)
    private val sparkMaxLife = FloatArray(sparkCount)
    private val sparkColor = IntArray(sparkCount)
    private var sparkCursor = 0
    private var flashTimer = 0f
    private var flashColor = 0xFFFFE5B8.toInt()
    private var shakeMag = 0f

    // Exposed interactive zones in view pixel coordinates
    val zones = ArrayList<IronTouchZone>(16)

    // Cosmetic degradation flag when frame times exceed budget on low-end GPUs
    @Volatile var lowDetailMode = false

    init {
        var s = 17113L
        fun nextF(): Float {
            s = (s * 1664525L + 1013904223L) and 0xFFFFFFFFL
            return (s.toFloat() / 4294967296f)
        }
        for (i in 0 until emberCount) {
            emberX[i] = nextF()
            emberY[i] = nextF()
            emberVx[i] = (nextF() - 0.5f) * 0.0007f
            emberVy[i] = -(0.00045f + nextF() * 0.00125f)
            emberSize[i] = 1.3f + nextF() * 2.5f
            emberAlpha[i] = 0.28f + nextF() * 0.58f
            emberWarm[i] = nextF() > 0.35f
        }
    }

    fun clearFx() {
        for (b in burstPool) b.active = false
        for (i in 0 until sparkCount) sparkActive[i] = false
        flashTimer = 0f
        shakeMag = 0f
    }

    fun pushEvents(events: List<IronEvent>, reducedMotion: Boolean) {
        if (events.isEmpty()) return
        for (e in events) {
            when (e.kind) {
                IronEventKind.HIT,
                IronEventKind.BREAK,
                IronEventKind.PARRY,
                IronEventKind.GUARD,
                IronEventKind.BRACE -> {
                    val fxColor = when (e.kind) {
                        IronEventKind.PARRY -> 0xFFFFF6B3.toInt()
                        IronEventKind.BREAK -> 0xFFFF4224.toInt()
                        IronEventKind.GUARD, IronEventKind.BRACE -> 0xFF8BE8EC.toInt()
                        else -> if (e.attackKind == IronAttackKind.BURST) {
                            IronEngine.roster.getOrNull(e.attacker)?.colorHex ?: 0xFFFFC14B.toInt()
                        } else {
                            0xFFFF9A40.toInt()
                        }
                    }
                    val callout = when {
                        e.kind == IronEventKind.PARRY -> "PARRY!"
                        e.kind == IronEventKind.BREAK -> "GUARD BREAK!"
                        e.kind == IronEventKind.BRACE -> "BRACED"
                        e.kind == IronEventKind.GUARD -> "BLOCK"
                        e.attackKind == IronAttackKind.BURST -> {
                            val name = IronEngine.roster.getOrNull(e.attacker)?.special?.uppercase() ?: "SPECIAL"
                            if (e.chain > 1) "$name x${e.chain}" else name
                        }
                        e.big || e.hard -> "HEAVY!"
                        else -> ""
                    }
                    spawnBurst(
                        x = e.x.toFloat(),
                        y = -e.y.toFloat(),
                        kind = e.kind,
                        dir = e.dir,
                        color = fxColor,
                        radius = if (e.big || e.kind == IronEventKind.BREAK) 66f else 42f,
                        label = callout,
                    )
                    if (!reducedMotion) {
                        val spCount = if (lowDetailMode) 4 else if (e.big || e.kind == IronEventKind.BREAK) 11 else 6
                        spawnSparks(e.x.toFloat(), -e.y.toFloat(), e.dir, fxColor, spCount, e.big || e.kind == IronEventKind.BREAK)
                        if (e.kind == IronEventKind.BREAK || e.attackKind == IronAttackKind.BURST || e.big) {
                            shakeMag = max(shakeMag, if (e.kind == IronEventKind.BREAK || e.attackKind == IronAttackKind.BURST) 9.5f else 5.2f)
                            flashTimer = 1f
                            flashColor = if (e.kind == IronEventKind.PARRY) 0xFFFFF8D0.toInt() else 0xFFFFDFB8.toInt()
                        } else if (e.kind == IronEventKind.HIT) {
                            shakeMag = max(shakeMag, 3.0f)
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    private fun spawnBurst(
        x: Float,
        y: Float,
        kind: IronEventKind,
        dir: Int,
        color: Int,
        radius: Float,
        label: String,
    ) {
        var slot = burstPool.firstOrNull { !it.active }
        if (slot == null) {
            slot = burstPool.maxByOrNull { it.age } ?: burstPool[0]
        }
        slot.active = true
        slot.x = x
        slot.y = y
        slot.age = 0
        slot.maxAge = if (label.isNotEmpty()) 30 else 18
        slot.kind = kind
        slot.dir = dir
        slot.color = color
        slot.radius = radius
        slot.label = label
    }

    private fun spawnSparks(x: Float, y: Float, dir: Int, color: Int, count: Int, heavy: Boolean) {
        var s = (sparkCursor * 977 + x.toInt() * 31 + y.toInt() * 17) and 0xFFFF
        for (i in 0 until count) {
            s = (s * 1664525 + 1013904223) and 0xFFFFFF
            val f1 = (s and 0xFFF) / 4096f
            s = (s * 1664525 + 1013904223) and 0xFFFFFF
            val f2 = (s and 0xFFF) / 4096f
            val idx = sparkCursor
            sparkCursor = (sparkCursor + 1) % sparkCount
            val spd = (if (heavy) 6.5f else 4.2f) + f1 * 7.2f
            val ang = (f2 - 0.5f) * 2.1f + (if (dir > 0) 0f else PI.toFloat())
            sparkActive[idx] = true
            sparkX[idx] = x
            sparkY[idx] = y
            sparkVx[idx] = cos(ang) * spd
            sparkVy[idx] = sin(ang) * spd - 2.6f
            sparkLife[idx] = 0f
            sparkMaxLife[idx] = 14f + f1 * 14f
            sparkColor[idx] = if (i % 3 == 0) 0xFFFFF4C8.toInt() else color
        }
    }

    fun stepVisuals(reducedMotion: Boolean) {
        if (!reducedMotion) {
            val activeEmbers = if (lowDetailMode) 18 else emberCount
            for (i in 0 until activeEmbers) {
                emberX[i] += emberVx[i]
                emberY[i] += emberVy[i]
                if (emberY[i] < -0.02f) {
                    emberY[i] = 0.92f
                    emberX[i] = (emberX[i] + 0.37f) % 1f
                }
                if (emberX[i] < 0f) emberX[i] += 1f
                if (emberX[i] > 1f) emberX[i] -= 1f
            }
            for (i in 0 until sparkCount) {
                if (!sparkActive[i]) continue
                sparkX[i] += sparkVx[i]
                sparkY[i] += sparkVy[i]
                sparkVy[i] += 0.36f
                sparkVx[i] *= 0.95f
                sparkLife[i] += 1f
                if (sparkLife[i] >= sparkMaxLife[i]) sparkActive[i] = false
            }
            shakeMag *= 0.78f
            if (shakeMag < 0.25f) shakeMag = 0f
            flashTimer = max(0f, flashTimer - 0.14f)
        } else {
            shakeMag = 0f
            flashTimer = 0f
        }
        for (b in burstPool) {
            if (!b.active) continue
            b.age++
            if (b.age >= b.maxAge) b.active = false
        }
    }

    fun draw(
        canvas: Canvas,
        viewW: Int,
        viewH: Int,
        topInsetPx: Float,
        bottomInsetPx: Float,
        leftInsetPx: Float,
        rightInsetPx: Float,
        isMenuPreview: Boolean,
        state: IronMatchState?,
        previewLeftId: Int,
        previewRightId: Int,
        previewTick: Int,
        soundEnabled: Boolean,
        reducedMotion: Boolean,
        heldControls: Set<String>,
        focusedZoneId: String?,
        showTouchControls: Boolean,
    ) {
        if (viewW <= 0 || viewH <= 0) return

        val vw = viewW.toFloat()
        val vh = viewH.toFloat()
        val aspect = (vw / vh).coerceIn(0.37f, 2.85f)
        val vert = aspect < 1.17f
        val logicalW = if (vert) 550f else max(914f, (540f * aspect).roundToInt().toFloat())
        val logicalH = logicalW / aspect
        val worldToView = min(vw / logicalW, vh / logicalH)
        val offsetX = (vw - logicalW * worldToView) * 0.5f
        val offsetY = (vh - logicalH * worldToView) * 0.5f

        val topSafeLog = max(0f, (topInsetPx - offsetY) / worldToView)
        val botSafeLog = max(0f, (bottomInsetPx - offsetY) / worldToView)
        val leftSafeLog = max(0f, (leftInsetPx - offsetX) / worldToView)
        val rightSafeLog = max(0f, (rightInsetPx - offsetX) / worldToView)

        val shortPortrait = vert && logicalH < 771f
        val floorY = when {
            isMenuPreview && vert -> min(logicalH * 0.56f, logicalH - botSafeLog - 350f).coerceAtLeast(320f)
            isMenuPreview -> logicalH * 0.80f
            vert && state?.mode == IronMode.VERSUS -> min(logicalH * 0.56f, logicalH - botSafeLog - 315f).coerceAtLeast(290f)
            vert && shortPortrait -> logicalH * 0.64f
            vert -> min(logicalH * 0.70f, logicalH - botSafeLog - 235f)
            else -> logicalH * 0.81f
        }

        ensureGeometryCache(viewW, viewH, logicalW, logicalH, floorY, offsetX, offsetY, worldToView)

        canvas.drawColor(0xFF0A0D12.toInt())

        // Shake transform in logical units
        val sx = if (!reducedMotion && shakeMag > 0.1f && state != null) {
            sin(state.elapsed * 1.9f) * shakeMag
        } else 0f
        val sy = if (!reducedMotion && shakeMag > 0.1f && state != null) {
            cos(state.elapsed * 2.5f) * shakeMag * 0.72f
        } else 0f

        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(worldToView, worldToView)

        // 1. Foundry backdrop + environmental atmosphere
        drawFoundryEnvironment(canvas, logicalW, logicalH, floorY, sx, sy, state?.elapsed ?: previewTick, reducedMotion, vert)

        // 2. Stage coordinate transform (keeps both fighters framed reliably inside viewport)
        val p0: IronFighterState
        val p1: IronFighterState
        if (!isMenuPreview && state != null && state.p.size >= 2) {
            p0 = state.p[0]
            p1 = state.p[1]
        } else {
            p0 = previewFighter(previewLeftId, seat = 0, dir = 1, x = -126.0)
            p1 = previewFighter(previewRightId, seat = 1, dir = -1, x = 126.0)
        }

        val midX = ((p0.x + p1.x) * 0.5).toFloat()
        val span = abs(p1.x - p0.x).toFloat()
        val desiredSpan = max(if (vert) 535f else 720f, span + 310f)
        val stageScale = (logicalW / desiredSpan).coerceIn(if (vert) 0.54f else 0.76f, if (vert) 0.88f else 1.04f)
        val camOffset = -midX * stageScale
        val stageCenterX = (logicalW * 0.5f + camOffset).coerceIn(
            logicalW * 0.5f - 170f * stageScale,
            logicalW * 0.5f + 170f * stageScale,
        )

        canvas.save()
        canvas.translate(stageCenterX + sx, floorY + sy)
        canvas.scale(stageScale, stageScale)

        // Floor contact shadows
        drawFloorShadow(canvas, p0.x.toFloat(), stageScale)
        drawFloorShadow(canvas, p1.x.toFloat(), stageScale)

        // Articulated fighters (draw attacker second so strikes layer cleanly above defender)
        val dist = abs(p1.x - p0.x)
        val tickVal = state?.elapsed ?: previewTick
        if (p0.attack != null && p1.attack == null) {
            rig.drawPose(canvas, p1, tickVal, dist)
            rig.drawPose(canvas, p0, tickVal, dist)
        } else {
            rig.drawPose(canvas, p0, tickVal, dist)
            rig.drawPose(canvas, p1, tickVal, dist)
        }

        // World-space spark particles & impact bursts
        drawWorldFx(canvas, reducedMotion)

        canvas.restore()

        // Screen-space bright flash (zero in reduced motion)
        if (!reducedMotion && flashTimer > 0.02f) {
            val alpha = (flashTimer * 44f).toInt().coerceIn(0, 56)
            fillPaint.color = (alpha shl 24) or (flashColor and 0x00FFFFFF)
            canvas.drawRect(0f, 0f, logicalW, logicalH, fillPaint)
        }

        // Clear zones before HUD/buttons populate them
        zones.clear()

        if (!isMenuPreview && state != null) {
            // 3. Top match HUD & action buttons (Pause / Sound)
            drawMatchHud(
                canvas = canvas,
                logicalW = logicalW,
                topSafe = topSafeLog,
                leftSafe = leftSafeLog,
                rightSafe = rightSafeLog,
                offsetX = offsetX,
                offsetY = offsetY,
                worldToView = worldToView,
                state = state,
                soundEnabled = soundEnabled,
                focusedZoneId = focusedZoneId,
            )

            // 4. Phase / KO banner
            drawPhaseBanner(canvas, logicalW, floorY, vert, state)

            // 5. Touch thumb controls (when interactive and needed)
            if (showTouchControls) {
                drawTouchControls(
                    canvas = canvas,
                    logicalW = logicalW,
                    logicalH = logicalH,
                    floorY = floorY,
                    botSafe = botSafeLog,
                    leftSafe = leftSafeLog,
                    rightSafe = rightSafeLog,
                    offsetX = offsetX,
                    offsetY = offsetY,
                    worldToView = worldToView,
                    vert = vert,
                    shortPortrait = shortPortrait,
                    state = state,
                    heldControls = heldControls,
                )
            }
        }

        canvas.restore()
    }

    private fun previewFighter(id: Int, seat: Int, dir: Int, x: Double): IronFighterState {
        val spec = IronEngine.roster[id.coerceIn(0, 2)]
        return IronFighterState(
            id = spec.id,
            i = seat,
            dir = dir,
            x = x,
            hp = spec.hp,
            trail = spec.hp.toDouble(),
            charge = 30.0,
        )
    }

    private fun ensureGeometryCache(
        viewW: Int,
        viewH: Int,
        logicalW: Float,
        logicalH: Float,
        floorY: Float,
        offsetX: Float,
        offsetY: Float,
        worldToView: Float,
    ) {
        if (cachedW == viewW && cachedH == viewH && abs(cachedFloorY - floorY) < 1f) return
        cachedW = viewW
        cachedH = viewH
        cachedFloorY = floorY

        foundryBitmap?.let { bmp ->
            val bw = bmp.width.toFloat()
            val bh = bmp.height.toFloat()
            val targetAspect = logicalW / max(1f, floorY + 54f)
            val bmpAspect = bw / max(1f, bh)
            if (bmpAspect > targetAspect) {
                val cropW = (bh * targetAspect).toInt().coerceIn(1, bmp.width)
                val x0 = (bmp.width - cropW) / 2
                backdropSrcRect.set(x0, 0, x0 + cropW, bmp.height)
            } else {
                val cropH = (bw / targetAspect).toInt().coerceIn(1, bmp.height)
                val y0 = ((bmp.height - cropH) * 0.42f).toInt().coerceIn(0, bmp.height - cropH)
                backdropSrcRect.set(0, y0, bmp.width, y0 + cropH)
            }
            backdropDstRect.set(-20f, -14f, logicalW + 20f, floorY + 42f)
        }

        topScrimShader = LinearGradient(
            0f, 0f, 0f, 155f,
            intArrayOf(0xDF0A0D12.toInt(), 0x8A0D1219.toInt(), 0x000D1219),
            floatArrayOf(0f, 0.56f, 1f),
            Shader.TileMode.CLAMP,
        )
        deckGradient = LinearGradient(
            0f, floorY, 0f, logicalH,
            intArrayOf(0xFF282F38.toInt(), 0xFF1A2027.toInt(), 0xFF0E1217.toInt()),
            floatArrayOf(0f, 0.16f, 1f),
            Shader.TileMode.CLAMP,
        )
        leftMoltenShader = RadialGradient(
            0f, floorY * 0.86f, logicalW * 0.36f,
            intArrayOf(0x66FF551A, 0x22FF7A2E, 0x00FF7A2E),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
        rightMoltenShader = RadialGradient(
            logicalW, floorY * 0.86f, logicalW * 0.36f,
            intArrayOf(0x66FF551A, 0x22FF7A2E, 0x00FF7A2E),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun drawFoundryEnvironment(
        canvas: Canvas,
        logicalW: Float,
        logicalH: Float,
        floorY: Float,
        sx: Float,
        sy: Float,
        tick: Int,
        reducedMotion: Boolean,
        vert: Boolean,
    ) {
        // Backdrop foundry artwork
        foundryBitmap?.let { bmp ->
            scratchRect.set(
                backdropDstRect.left + sx * 0.3f,
                backdropDstRect.top + sy * 0.3f,
                backdropDstRect.right + sx * 0.3f,
                backdropDstRect.bottom + sy * 0.3f,
            )
            bitmapPaint.alpha = 218
            canvas.drawBitmap(bmp, backdropSrcRect, scratchRect, bitmapPaint)
        }

        // Top depth scrim
        topScrimShader?.let {
            shaderPaint.shader = it
            shaderPaint.alpha = 255
            canvas.drawRect(0f, 0f, logicalW, 155f, shaderPaint)
        }

        // Dusty shafts of sunlight cutting across the foundry
        fillPaint.color = 0x16FFE2A6
        drawSlantBeam(canvas, logicalW * 0.14f, 0f, logicalW * 0.30f, logicalW * 0.46f, floorY)
        fillPaint.color = 0x11FFE09E
        drawSlantBeam(canvas, logicalW * 0.56f, 0f, logicalW * 0.68f, logicalW * 0.84f, floorY)

        // Molten furnace glow at left and right edges
        leftMoltenShader?.let {
            shaderPaint.shader = it
            shaderPaint.alpha = if (reducedMotion) 190 else (185 + (sin(tick * 0.06f) * 35f).toInt()).coerceIn(130, 240)
            canvas.drawRect(0f, 0f, logicalW * 0.42f, floorY, shaderPaint)
        }
        rightMoltenShader?.let {
            shaderPaint.shader = it
            shaderPaint.alpha = if (reducedMotion) 190 else (185 + (cos(tick * 0.055f) * 35f).toInt()).coerceIn(130, 240)
            canvas.drawRect(logicalW * 0.58f, 0f, logicalW, floorY, shaderPaint)
        }

        // Drifting embers
        val emberMax = if (lowDetailMode) 18 else emberCount
        for (i in 0 until emberMax) {
            val a = (emberAlpha[i] * 255f).toInt().coerceIn(20, 230)
            fillPaint.color = (a shl 24) or (if (emberWarm[i]) 0xFF7B2E else 0xFFE38C)
            val ex = emberX[i] * logicalW
            val ey = emberY[i] * floorY
            canvas.drawCircle(ex, ey, emberSize[i], fillPaint)
        }

        // Worn riveted steel floor deck + lower abyss
        deckGradient?.let {
            shaderPaint.shader = it
            shaderPaint.alpha = 255
            canvas.drawRect(0f, floorY, logicalW, logicalH, shaderPaint)
        }
        // Top floor highlight edge
        fillPaint.color = 0xFF566270.toInt()
        canvas.drawRect(0f, floorY - 3f, logicalW, floorY + 7f, fillPaint)
        fillPaint.color = 0xFF9AA3AB.toInt()
        canvas.drawRect(0f, floorY - 3f, logicalW, floorY, fillPaint)
        fillPaint.color = 0xFF10151C.toInt()
        canvas.drawRect(0f, floorY + 18f, logicalW, floorY + 23f, fillPaint)

        // Rivets along floor steel lip
        val rivetStep = 36f
        var rx = 18f
        while (rx < logicalW) {
            fillPaint.color = 0xFF12171E.toInt()
            canvas.drawCircle(rx, floorY + 9f, 3.2f, fillPaint)
            fillPaint.color = 0xFF7A8590.toInt()
            canvas.drawCircle(rx - 0.6f, floorY + 8.4f, 1.8f, fillPaint)
            rx += rivetStep
        }
    }

    private fun drawSlantBeam(canvas: Canvas, x0: Float, y0: Float, x1: Float, bottomCenterX: Float, floorY: Float) {
        scratchPath.rewind()
        scratchPath.moveTo(x0, y0)
        scratchPath.lineTo(x1, y0)
        scratchPath.lineTo(bottomCenterX + 80f, floorY)
        scratchPath.lineTo(bottomCenterX - 65f, floorY)
        scratchPath.close()
        canvas.drawPath(scratchPath, fillPaint)
    }

    private fun drawFloorShadow(canvas: Canvas, x: Float, stageScale: Float) {
        val alpha = 128
        fillPaint.color = (alpha shl 24) or 0x070A0F
        scratchRect.set(x - 62f, -13f, x + 62f, 11f)
        canvas.drawOval(scratchRect, fillPaint)
    }

    private fun drawWorldFx(canvas: Canvas, reducedMotion: Boolean) {
        // Sparks
        if (!reducedMotion) {
            for (i in 0 until sparkCount) {
                if (!sparkActive[i]) continue
                val t = 1f - (sparkLife[i] / sparkMaxLife[i]).coerceIn(0f, 1f)
                val a = (t * 255f).toInt().coerceIn(0, 255)
                strokePaint.color = (a shl 24) or (sparkColor[i] and 0x00FFFFFF)
                strokePaint.strokeWidth = 3.2f * t + 1.1f
                canvas.drawLine(
                    sparkX[i],
                    sparkY[i],
                    sparkX[i] - sparkVx[i] * 2.1f,
                    sparkY[i] - sparkVy[i] * 2.1f,
                    strokePaint,
                )
            }
        }

        // Starbursts & floating callouts
        for (b in burstPool) {
            if (!b.active) continue
            val t = b.age.toFloat() / b.maxAge.toFloat()
            val inv = (1f - t).coerceIn(0f, 1f)
            if (b.age < 14) {
                val r = b.radius * (0.4f + (b.age / 14f) * 0.9f)
                val alpha = ((1f - b.age / 14f) * 235f).toInt().coerceIn(0, 235)
                strokePaint.color = (alpha shl 24) or (b.color and 0x00FFFFFF)
                strokePaint.strokeWidth = if (b.kind == IronEventKind.PARRY) 4.5f else 3f
                canvas.drawCircle(b.x, b.y, r, strokePaint)
                if (!reducedMotion && b.age < 9) {
                    fillPaint.color = ((alpha * 0.7f).toInt() shl 24) or 0xFFF2C8
                    val ray = r * 0.95f
                    for (k in 0..5) {
                        val a = k * (PI.toFloat() / 3f) + b.dir * 0.25f
                        canvas.drawLine(
                            b.x + cos(a) * (ray * 0.35f),
                            b.y + sin(a) * (ray * 0.35f),
                            b.x + cos(a) * ray,
                            b.y + sin(a) * ray,
                            strokePaint,
                        )
                    }
                }
            }
            if (b.label.isNotEmpty()) {
                val liftY = b.y - 44f - t * 26f
                val alpha = (min(1f, inv * 1.4f) * 255f).toInt().coerceIn(0, 255)
                hudTextPaint.textSize = 27f
                hudTextPaint.typeface = displayTypeface
                hudTextPaint.color = (alpha shl 24) or 0x11151C
                canvas.drawText(b.label, b.x + 2f, liftY + 2f, hudTextPaint)
                hudTextPaint.color = (alpha shl 24) or (b.color and 0x00FFFFFF)
                canvas.drawText(b.label, b.x, liftY, hudTextPaint)
            }
        }
    }

    private fun drawMatchHud(
        canvas: Canvas,
        logicalW: Float,
        topSafe: Float,
        leftSafe: Float,
        rightSafe: Float,
        offsetX: Float,
        offsetY: Float,
        worldToView: Float,
        state: IronMatchState,
        soundEnabled: Boolean,
        focusedZoneId: String?,
    ) {
        if (state.p.size < 2) return
        val yTop = topSafe + 18f
        val barH = 22f
        val padSide = max(14f, max(leftSafe, rightSafe) + 12f)
        val timerW = 68f
        val utilBtnSize = max(44f, (48f * density) / worldToView)
        val utilGap = 8f

        // Right-edge & Left-edge utility buttons (Pause on top-left or top-center-ish clean corner, Sound beside it)
        // Put Pause at top-left, Sound at top-right OR place both cleanly beside the bars. Wait:
        // Placing compact Pause + Sound at extreme top-right & Pause at top-left (or together top-left/right):
        // Better: compact top bar row above armor OR flanking the armor bars! Let's flank neatly at outer corners so nothing overlaps bars!
        val pauseCx = padSide + utilBtnSize * 0.5f
        val pauseCy = yTop + utilBtnSize * 0.5f
        val soundCx = logicalW - padSide - utilBtnSize * 0.5f
        val soundCy = yTop + utilBtnSize * 0.5f

        drawUtilityButton(canvas, "pause", pauseCx, pauseCy, utilBtnSize * 0.5f, soundEnabled = true, isPause = true, focused = focusedZoneId == "pause")
        drawUtilityButton(canvas, "sound", soundCx, soundCy, utilBtnSize * 0.5f, soundEnabled = soundEnabled, isPause = false, focused = focusedZoneId == "sound")

        zones.add(
            IronTouchZone(
                id = "pause",
                label = "Pause",
                cx = offsetX + pauseCx * worldToView,
                cy = offsetY + pauseCy * worldToView,
                r = (utilBtnSize * 0.56f) * worldToView,
            ),
        )
        zones.add(
            IronTouchZone(
                id = "sound",
                label = "Sound",
                cx = offsetX + soundCx * worldToView,
                cy = offsetY + soundCy * worldToView,
                r = (utilBtnSize * 0.56f) * worldToView,
            ),
        )

        val hudLeft = padSide + utilBtnSize + 10f
        val hudRight = logicalW - padSide - utilBtnSize - 10f
        val midX = (hudLeft + hudRight) * 0.5f
        val trackW = max(90f, (hudRight - hudLeft - timerW - 20f) * 0.5f)

        // Central timer badge
        fillPaint.color = 0xE6141920.toInt()
        drawParallelogram(canvas, midX - timerW * 0.5f, yTop, timerW, 40f, 6f)
        strokePaint.color = 0xFF8C7D6B.toInt()
        strokePaint.strokeWidth = 1.6f
        canvas.drawPath(scratchPath, strokePaint)

        hudTextPaint.typeface = displayTypeface
        hudTextPaint.textAlign = Paint.Align.CENTER
        hudTextPaint.textSize = 27f
        hudTextPaint.color = if (state.mode != IronMode.PRACTICE && state.left <= 10 * 60) {
            0xFFFF5A3D.toInt()
        } else {
            0xFFF8EAD6.toInt()
        }
        val timeText = if (state.mode == IronMode.PRACTICE) "∞" else "${max(0, ceil(state.left / 60.0).toInt())}"
        canvas.drawText(timeText, midX, yTop + 29f, hudTextPaint)

        // Draw left (seat 0) and right (seat 1) armour & power meters
        drawFighterHudSide(canvas, state, seat = 0, xEdge = hudLeft, innerEdge = midX - timerW * 0.5f - 10f, yTop = yTop, barH = barH, trackW = trackW)
        drawFighterHudSide(canvas, state, seat = 1, xEdge = hudRight, innerEdge = midX + timerW * 0.5f + 10f, yTop = yTop, barH = barH, trackW = trackW)
    }

    private fun drawFighterHudSide(
        canvas: Canvas,
        state: IronMatchState,
        seat: Int,
        xEdge: Float,
        innerEdge: Float,
        yTop: Float,
        barH: Float,
        trackW: Float,
    ) {
        val f = state.p[seat]
        val spec = IronEngine.roster[f.id]
        val maxHp = spec.hp.toFloat()
        val hpFrac = (f.hp / maxHp).coerceIn(0f, 1f)
        val trailFrac = (f.trail.toFloat() / maxHp).coerceIn(hpFrac, 1f)
        val chargeFrac = (f.charge.toFloat() / 100f).coerceIn(0f, 1f)
        val leftSide = seat == 0
        val bx = if (leftSide) xEdge else innerEdge

        // Background track
        fillPaint.color = 0xD910151C.toInt()
        drawParallelogram(canvas, bx, yTop, trackW, barH, 6f)
        strokePaint.color = 0xFF6B6257.toInt()
        strokePaint.strokeWidth = 1.5f
        canvas.drawPath(scratchPath, strokePaint)

        // Damage trail fill
        if (trailFrac > 0.005f) {
            fillPaint.color = 0xFFFFDFB0.toInt()
            val tw = trackW * trailFrac
            val tx = if (leftSide) bx + (trackW - tw) else bx
            drawParallelogram(canvas, tx, yTop + 2f, tw, barH - 4f, 5f)
        }
        // Active armour fill
        if (hpFrac > 0.005f) {
            fillPaint.color = spec.colorHex
            val aw = trackW * hpFrac
            val ax = if (leftSide) bx + (trackW - aw) else bx
            drawParallelogram(canvas, ax, yTop + 2f, aw, barH - 4f, 5f)
        }

        // Power meter strip below armor bar
        val pY = yTop + barH + 5f
        fillPaint.color = 0xD910151C.toInt()
        drawParallelogram(canvas, bx, pY, trackW, 9f, 3f)
        if (chargeFrac > 0.005f) {
            fillPaint.color = if (chargeFrac >= 0.999f) 0xFFFFC845.toInt() else 0xFF47C7BE.toInt()
            val cw = trackW * chargeFrac
            val cx = if (leftSide) bx + (trackW - cw) else bx
            drawParallelogram(canvas, cx, pY + 1.2f, cw, 6.6f, 2f)
        }

        // Nameplate + role + SPECIAL READY
        val roleTag = when {
            seat == 0 -> "P1"
            state.mode == IronMode.VERSUS -> "P2"
            state.mode == IronMode.PRACTICE -> "DUMMY"
            else -> "CPU"
        }
        bodyTextPaint.typeface = displayTypeface
        bodyTextPaint.textSize = 15.5f
        bodyTextPaint.textAlign = if (leftSide) Paint.Align.LEFT else Paint.Align.RIGHT
        bodyTextPaint.color = 0xFFF8EAD6.toInt()
        val labelX = if (leftSide) bx + 4f else bx + trackW - 4f
        val baseLabelY = pY + 25f
        canvas.drawText("${spec.name.uppercase()} ${spec.serial} · $roleTag", labelX, baseLabelY, bodyTextPaint)

        if (chargeFrac >= 0.999f) {
            bodyTextPaint.color = 0xFFFFC845.toInt()
            bodyTextPaint.textSize = 14.5f
            canvas.drawText("SPECIAL READY", labelX, baseLabelY + 16f, bodyTextPaint)
        }

        // Round markers (2 pips near timer) in competitive modes
        if (state.mode != IronMode.PRACTICE) {
            val wins = state.score[seat]
            val pipBaseX = if (leftSide) innerEdge - 10f else bx + 10f
            val pipDir = if (leftSide) -1f else 1f
            for (r in 0..1) {
                val px = pipBaseX + pipDir * (r * 15f)
                val py = pY + 20f
                val won = r < wins
                fillPaint.color = if (won) 0xFFFFC845.toInt() else 0xAA1B2129.toInt()
                canvas.drawCircle(px, py, 5.2f, fillPaint)
                strokePaint.color = if (won) 0xFFFFF3D4.toInt() else 0xFF7D7265.toInt()
                strokePaint.strokeWidth = 1.4f
                canvas.drawCircle(px, py, 5.2f, strokePaint)
            }
        } else if (!leftSide && f.last.isNotEmpty()) {
            // Practice mode combo/status feedback on right nameplate
            bodyTextPaint.color = 0xFF94EACF.toInt()
            bodyTextPaint.textSize = 14f
            canvas.drawText("LAST: ${f.last.uppercase()}", labelX, baseLabelY + 16f, bodyTextPaint)
        }
    }

    private fun drawUtilityButton(
        canvas: Canvas,
        id: String,
        cx: Float,
        cy: Float,
        r: Float,
        soundEnabled: Boolean,
        isPause: Boolean,
        focused: Boolean,
    ) {
        fillPaint.color = 0xDB151A22.toInt()
        canvas.drawCircle(cx, cy, r, fillPaint)
        strokePaint.color = if (focused) 0xFFFFC845.toInt() else 0xFF8C7E6D.toInt()
        strokePaint.strokeWidth = if (focused) 2.8f else 1.6f
        canvas.drawCircle(cx, cy, r, strokePaint)

        if (isPause) {
            fillPaint.color = 0xFFF8EAD6.toInt()
            val bw = r * 0.24f
            val bh = r * 0.72f
            canvas.drawRect(cx - bw * 1.4f, cy - bh * 0.5f, cx - bw * 0.4f, cy + bh * 0.5f, fillPaint)
            canvas.drawRect(cx + bw * 0.4f, cy - bh * 0.5f, cx + bw * 1.4f, cy + bh * 0.5f, fillPaint)
        } else {
            // Speaker glyph + mute slash if disabled
            fillPaint.color = if (soundEnabled) 0xFFF8EAD6.toInt() else 0xFF8A7F72.toInt()
            val s = r * 0.45f
            scratchPath.rewind()
            scratchPath.moveTo(cx - s * 0.75f, cy - s * 0.35f)
            scratchPath.lineTo(cx - s * 0.2f, cy - s * 0.35f)
            scratchPath.lineTo(cx + s * 0.35f, cy - s * 0.85f)
            scratchPath.lineTo(cx + s * 0.35f, cy + s * 0.85f)
            scratchPath.lineTo(cx - s * 0.2f, cy + s * 0.35f)
            scratchPath.lineTo(cx - s * 0.75f, cy + s * 0.35f)
            scratchPath.close()
            canvas.drawPath(scratchPath, fillPaint)
            if (soundEnabled) {
                strokePaint.color = 0xFFF8EAD6.toInt()
                strokePaint.strokeWidth = 1.9f
                scratchRect.set(cx + s * 0.1f, cy - s * 0.48f, cx + s * 0.78f, cy + s * 0.48f)
                canvas.drawArc(scratchRect, -50f, 100f, false, strokePaint)
            } else {
                strokePaint.color = 0xFFFF522B.toInt()
                strokePaint.strokeWidth = 2.4f
                canvas.drawLine(cx - s * 0.85f, cy + s * 0.75f, cx + s * 0.85f, cy - s * 0.75f, strokePaint)
            }
        }
    }

    private fun drawPhaseBanner(
        canvas: Canvas,
        logicalW: Float,
        floorY: Float,
        vert: Boolean,
        state: IronMatchState,
    ) {
        val text: String
        val sub: String
        val accent: Int
        when (state.phase) {
            IronPhase.INTRO -> {
                if (state.delay > 26) {
                    text = if (state.mode == IronMode.PRACTICE) "TRAINING DECK" else "ROUND ${state.round}"
                    sub = if (state.mode == IronMode.PRACTICE) "NO TIMER · FAST METER" else "FIRST TO TWO ROUNDS"
                    accent = 0xFFF8EAD6.toInt()
                } else {
                    text = "FIGHT!"
                    sub = ""
                    accent = 0xFFFF522B.toInt()
                }
            }
            IronPhase.ROUND, IronPhase.DONE -> {
                text = when {
                    state.reason == "ko" && state.winner < 0 -> "DOUBLE K.O.!"
                    state.reason == "ko" -> "K.O.!"
                    state.reason == "time" && state.winner < 0 -> "DRAW"
                    else -> "TIME OVER!"
                }
                sub = when {
                    state.winner in 0..1 -> "${IronEngine.roster[state.p[state.winner].id].name.uppercase()} TAKES ROUND ${state.round}"
                    else -> "ROUND REPLAYED"
                }
                accent = 0xFFFFC845.toInt()
            }
            else -> return
        }

        val bannerY = floorY * (if (vert) 0.37f else 0.33f)
        val bw = if (vert) 290f else 340f
        val bh = if (sub.isNotEmpty()) 68f else 52f
        val bx = (logicalW - bw) * 0.5f

        fillPaint.color = 0xE614181F.toInt()
        drawParallelogram(canvas, bx, bannerY - bh * 0.5f, bw, bh, 12f)
        strokePaint.color = accent
        strokePaint.strokeWidth = 2.4f
        canvas.drawPath(scratchPath, strokePaint)

        hudTextPaint.typeface = displayTypeface
        hudTextPaint.textAlign = Paint.Align.CENTER
        hudTextPaint.textSize = 34f
        hudTextPaint.color = accent
        val titleY = if (sub.isNotEmpty()) bannerY + 2f else bannerY + 12f
        canvas.drawText(text, logicalW * 0.5f, titleY, hudTextPaint)

        if (sub.isNotEmpty()) {
            bodyTextPaint.typeface = boldTypeface
            bodyTextPaint.textAlign = Paint.Align.CENTER
            bodyTextPaint.textSize = 13.5f
            bodyTextPaint.color = 0xFFD9C7AF.toInt()
            canvas.drawText(sub, logicalW * 0.5f, bannerY + 22f, bodyTextPaint)
        }
    }

    private fun drawTouchControls(
        canvas: Canvas,
        logicalW: Float,
        logicalH: Float,
        floorY: Float,
        botSafe: Float,
        leftSafe: Float,
        rightSafe: Float,
        offsetX: Float,
        offsetY: Float,
        worldToView: Float,
        vert: Boolean,
        shortPortrait: Boolean,
        state: IronMatchState,
        heldControls: Set<String>,
    ) {
        if (state.p.size < 2) return
        val minTouchR = (24f * density) / worldToView // Guarantees >= 48 dp physical targets
        val p1Ready = state.p[0].charge >= 100.0
        val p2Ready = state.p[1].charge >= 100.0

        if (state.mode == IronMode.VERSUS) {
            if (vert) {
                // Dual-player portrait compact pads: P1 lower half bottom-left? Wait: place P1 bottom row + P2 mirrored above deck edge cleanly
                val deckTop = floorY + 26f
                val deckBot = logicalH - botSafe - 14f
                val availH = max(140f, deckBot - deckTop)
                val r = max(minTouchR, min(33f, availH * 0.19f))
                val padX = max(16f, max(leftSafe, rightSafe) + 10f)
                val gap = r * 2.18f

                // P1 (bottom row, facing right)
                val y1 = deckBot - r - 8f
                val y1Top = y1 - r * 2.05f
                addCircleButton(canvas, "0left", "◀", "", padX + r, y1, r, 0xFFEAD9C0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "0right", "▶", "", padX + r + gap, y1, r, 0xFFEAD9C0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "0guard", "GRD", "", padX + r + gap * 0.5f, y1Top, r * 0.96f, 0xFF8CE2E6.toInt(), true, heldControls, offsetX, offsetY, worldToView)

                val rx = logicalW - padX - r
                addCircleButton(canvas, "0jab", "JAB", "", rx - gap, y1, r, 0xFFF8EAD6.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "0heavy", "HVY", "", rx, y1, r, 0xFFFF7A38.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "0burst", "SPL", if (p1Ready) "RDY" else "", rx - gap * 0.5f, y1Top, r * 0.96f, if (p1Ready) 0xFFFFC845.toInt() else 0xFF5C626B.toInt(), p1Ready, heldControls, offsetX, offsetY, worldToView)

                // P2 top deck row just below floor
                val y2 = deckTop + r + 8f
                val y2Sub = y2 + r * 1.96f
                if (y2Sub + r < y1Top - r * 0.85f) {
                    addCircleButton(canvas, "1left", "◀", "P2", padX + r, y2, r * 0.95f, 0xFF9ACCD0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                    addCircleButton(canvas, "1right", "▶", "P2", padX + r + gap, y2, r * 0.95f, 0xFF9ACCD0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                    addCircleButton(canvas, "1guard", "GRD", "P2", padX + r + gap * 0.5f, y2Sub, r * 0.92f, 0xFF8CE2E6.toInt(), true, heldControls, offsetX, offsetY, worldToView)

                    addCircleButton(canvas, "1jab", "JAB", "P2", rx - gap, y2, r * 0.95f, 0xFFD9C7AF.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                    addCircleButton(canvas, "1heavy", "HVY", "P2", rx, y2, r * 0.95f, 0xFFFF7A38.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                    addCircleButton(canvas, "1burst", "SPL", if (p2Ready) "P2" else "", rx - gap * 0.5f, y2Sub, r * 0.92f, if (p2Ready) 0xFFFFC845.toInt() else 0xFF5C626B.toInt(), p2Ready, heldControls, offsetX, offsetY, worldToView)
                }
            } else {
                // 2 Players Landscape (preferred): P1 lower-left, P2 lower-right
                val r = max(minTouchR, 33f)
                val gap = r * 2.18f
                val padSide = max(16f, max(leftSafe, rightSafe) + 12f)
                val botY = logicalH - botSafe - r - 12f
                val topY = botY - r * 2.02f

                // P1 cluster on Left
                addCircleButton(canvas, "0left", "◀", "P1", padSide + r, botY, r, 0xFFEAD9C0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "0right", "▶", "P1", padSide + r + gap, botY, r, 0xFFEAD9C0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "0guard", "GRD", "", padSide + r + gap * 0.5f, topY, r * 0.94f, 0xFF8CE2E6.toInt(), true, heldControls, offsetX, offsetY, worldToView)

                val p1AtkX = padSide + r + gap * 2.15f
                addCircleButton(canvas, "0jab", "JAB", "", p1AtkX, botY, r, 0xFFF8EAD6.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "0heavy", "HVY", "", p1AtkX + gap, botY, r, 0xFFFF7A38.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "0burst", "SPL", if (p1Ready) "RDY" else "", p1AtkX + gap * 0.5f, topY, r * 0.94f, if (p1Ready) 0xFFFFC845.toInt() else 0xFF5C626B.toInt(), p1Ready, heldControls, offsetX, offsetY, worldToView)

                // P2 cluster on Right
                val p2Right = logicalW - padSide - r
                addCircleButton(canvas, "1heavy", "HVY", "", p2Right, botY, r, 0xFFFF7A38.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "1jab", "JAB", "", p2Right - gap, botY, r, 0xFFF8EAD6.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "1burst", "SPL", if (p2Ready) "RDY" else "", p2Right - gap * 0.5f, topY, r * 0.94f, if (p2Ready) 0xFFFFC845.toInt() else 0xFF5C626B.toInt(), p2Ready, heldControls, offsetX, offsetY, worldToView)

                val p2MoveR = p2Right - gap * 2.15f
                addCircleButton(canvas, "1right", "▶", "P2", p2MoveR, botY, r, 0xFF9ACCD0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "1left", "◀", "P2", p2MoveR - gap, botY, r, 0xFF9ACCD0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
                addCircleButton(canvas, "1guard", "GRD", "", p2MoveR - gap * 0.5f, topY, r * 0.94f, 0xFF8CE2E6.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            }
            return
        }

        // Single-player controls (CPU or Practice)
        if (vert) {
            val deckTop = floorY + 30f
            val deckBot = logicalH - botSafe - 16f
            val availH = max(130f, deckBot - deckTop)
            val r = max(minTouchR, if (shortPortrait) 35f else min(42f, availH * 0.25f))
            val gap = r * 2.22f
            val padSide = max(18f, max(leftSafe, rightSafe) + 12f)
            val rowLow = deckBot - r - 10f
            val rowHigh = max(deckTop + r + 8f, rowLow - r * 2.18f)

            addCircleButton(canvas, "0left", "◀", "BACK", padSide + r, rowLow, r, 0xFFEAD9C0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            addCircleButton(canvas, "0right", "▶", "FWD", padSide + r + gap, rowLow, r, 0xFFEAD9C0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            addCircleButton(canvas, "0guard", "GUARD", "PARRY", padSide + r + gap * 0.5f, rowHigh, r * 0.96f, 0xFF8CE2E6.toInt(), true, heldControls, offsetX, offsetY, worldToView)

            val rx = logicalW - padSide - r
            addCircleButton(canvas, "0jab", "JAB", "FAST", rx - gap, rowLow, r, 0xFFF8EAD6.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            addCircleButton(canvas, "0heavy", "HEAVY", "BREAK", rx, rowLow, r, 0xFFFF7A38.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            addCircleButton(canvas, "0burst", "SPECIAL", if (p1Ready) "READY" else "${state.p[0].charge.toInt()}%", rx - gap * 0.5f, rowHigh, r * 0.96f, if (p1Ready) 0xFFFFC845.toInt() else 0xFF5C626B.toInt(), p1Ready, heldControls, offsetX, offsetY, worldToView)
        } else {
            val r = max(minTouchR, 40f)
            val gap = r * 2.25f
            val padSide = max(20f, max(leftSafe, rightSafe) + 14f)
            val rowLow = logicalH - botSafe - r - 14f
            val rowHigh = rowLow - r * 2.15f

            addCircleButton(canvas, "0left", "◀", "BACK", padSide + r, rowLow, r, 0xFFEAD9C0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            addCircleButton(canvas, "0right", "▶", "FWD", padSide + r + gap, rowLow, r, 0xFFEAD9C0.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            addCircleButton(canvas, "0guard", "GUARD", "", padSide + r + gap * 0.5f, rowHigh, r * 0.94f, 0xFF8CE2E6.toInt(), true, heldControls, offsetX, offsetY, worldToView)

            val rx = logicalW - padSide - r
            addCircleButton(canvas, "0jab", "JAB", "", rx - gap, rowLow, r, 0xFFF8EAD6.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            addCircleButton(canvas, "0heavy", "HEAVY", "", rx, rowLow, r, 0xFFFF7A38.toInt(), true, heldControls, offsetX, offsetY, worldToView)
            addCircleButton(canvas, "0burst", "SPECIAL", if (p1Ready) "READY" else "${state.p[0].charge.toInt()}%", rx - gap * 0.5f, rowHigh, r * 0.94f, if (p1Ready) 0xFFFFC845.toInt() else 0xFF5C626B.toInt(), p1Ready, heldControls, offsetX, offsetY, worldToView)
        }
    }

    private fun addCircleButton(
        canvas: Canvas,
        id: String,
        label: String,
        sub: String,
        cx: Float,
        cy: Float,
        r: Float,
        accent: Int,
        enabled: Boolean,
        heldControls: Set<String>,
        offsetX: Float,
        offsetY: Float,
        worldToView: Float,
    ) {
        val pressed = heldControls.contains(id)
        val yDraw = if (pressed) cy + 2.5f else cy
        fillPaint.color = when {
            pressed -> (0xEE shl 24) or (accent and 0x00FFFFFF)
            !enabled -> 0xB811161D.toInt()
            else -> 0xD8151B24.toInt()
        }
        canvas.drawCircle(cx, yDraw, r, fillPaint)

        strokePaint.color = when {
            pressed -> 0xFFFFF8E2.toInt()
            enabled -> accent
            else -> 0xFF4F555E.toInt()
        }
        strokePaint.strokeWidth = if (pressed) 3.0f else 2.0f
        canvas.drawCircle(cx, yDraw, r, strokePaint)

        hudTextPaint.typeface = displayTypeface
        hudTextPaint.textAlign = Paint.Align.CENTER
        hudTextPaint.textSize = if (label.length <= 2) r * 0.52f else r * 0.39f
        hudTextPaint.color = if (pressed) 0xFF11151C.toInt() else if (enabled) accent else 0xFF7B8088.toInt()
        val labelY = if (sub.isNotEmpty()) yDraw + hudTextPaint.textSize * 0.16f else yDraw + hudTextPaint.textSize * 0.34f
        canvas.drawText(label, cx, labelY, hudTextPaint)

        if (sub.isNotEmpty()) {
            bodyTextPaint.typeface = textTypeface
            bodyTextPaint.textAlign = Paint.Align.CENTER
            bodyTextPaint.textSize = r * 0.24f
            bodyTextPaint.color = if (pressed) 0xFF1D1A16.toInt() else 0xFFB8A996.toInt()
            canvas.drawText(sub, cx, yDraw + r * 0.58f, bodyTextPaint)
        }

        zones.add(
            IronTouchZone(
                id = id,
                label = label,
                sub = sub,
                cx = offsetX + cx * worldToView,
                cy = offsetY + cy * worldToView,
                r = (r * 1.12f) * worldToView,
                color = accent,
                enabled = enabled,
            ),
        )
    }

    private fun drawParallelogram(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, slant: Float) {
        val s = min(slant, w * 0.22f)
        scratchPath.rewind()
        scratchPath.moveTo(x + s, y)
        scratchPath.lineTo(x + w, y)
        scratchPath.lineTo(x + w - s, y + h)
        scratchPath.lineTo(x, y + h)
        scratchPath.close()
        canvas.drawPath(scratchPath, fillPaint)
    }
}
