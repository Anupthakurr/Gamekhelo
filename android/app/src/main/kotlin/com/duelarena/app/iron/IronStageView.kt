package com.duelarena.app.iron

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.duelarena.core.IronEngine
import com.duelarena.core.IronMatchState
import com.duelarena.core.IronMode
import com.duelarena.core.IronPhase
import kotlin.math.hypot

/**
 * Hardware-accelerated drawing surface driving the fixed 60 Hz Iron Circuit simulation
 * via [Choreographer.FrameCallback] without per-frame Compose recomposition.
 *
 * Manages simultaneous multi-touch pointer isolation via [IronControlState], physical keyboard
 * actions (`A/D/S/F/G/H`, `Arrows/Down/J/K/L`, `P`, `M`, `Esc`), automatic pause on focus
 * loss or frame hiatus > 0.60 s, and subtle cosmetic degradation if sustained frame times exceed budget.
 */
@SuppressLint("ViewConstructor")
class IronStageView(
    context: Context,
    private val controls: IronControlState,
    private val onStepTick: () -> Unit,
    private val onTogglePause: () -> Unit,
    private val onToggleSound: () -> Unit,
    private val onFocusLostPause: () -> Unit,
) : View(context), Choreographer.FrameCallback {

    private val renderer = IronArenaRenderer(context)

    @Volatile var isMenuPreview: Boolean = true
    @Volatile var matchState: IronMatchState? = null
    @Volatile var previewLeftId: Int = 0
    @Volatile var previewRightId: Int = 1
    @Volatile var soundEnabled: Boolean = true
    @Volatile var reducedMotion: Boolean = false
    @Volatile var isPaused: Boolean = false
    @Volatile var showTouchControls: Boolean = true

    private var previewTick = 0
    private var lastFrameNanos = 0L
    private var accumulatorSec = 0.0
    private var slowFrameStreak = 0
    private var running = false

    private var topInsetPx = 0f
    private var bottomInsetPx = 0f
    private var leftInsetPx = 0f
    private var rightInsetPx = 0f

    private var focusedZoneId: String? = null

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        contentDescription = "Iron Circuit robot fighting arena"
        setWillNotDraw(false)
        setLayerType(LAYER_TYPE_NONE, null)

        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            topInsetPx = sys.top.toFloat()
            bottomInsetPx = sys.bottom.toFloat()
            leftInsetPx = sys.left.toFloat()
            rightInsetPx = sys.right.toFloat()
            insets
        }
    }

    fun getRenderer(): IronArenaRenderer = renderer

    fun startLoop() {
        if (running) return
        running = true
        lastFrameNanos = 0L
        accumulatorSec = 0.0
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stopLoop() {
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        lastFrameNanos = 0L
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ViewCompat.requestApplyInsets(this)
        startLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            controls.clearAll()
            val cur = matchState
            if (!isMenuPreview && cur != null && !isPaused && cur.phase != IronPhase.DONE) {
                onFocusLostPause()
            }
        }
        invalidate()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return

        val prev = lastFrameNanos
        lastFrameNanos = frameTimeNanos
        if (prev != 0L) {
            val rawSec = (frameTimeNanos - prev) * 1e-9
            if (rawSec > 0.60) {
                // App was suspended or backgrounded -> pause combat safely and clear stuck pointers
                controls.clearAll()
                val cur = matchState
                if (!isMenuPreview && cur != null && !isPaused && cur.phase != IronPhase.DONE) {
                    onFocusLostPause()
                }
            } else {
                // Adaptive quality monitor for low-end GPUs
                if (rawSec > 0.026) {
                    slowFrameStreak++
                    if (slowFrameStreak >= 25) renderer.lowDetailMode = true
                } else if (rawSec < 0.019 && slowFrameStreak > 0) {
                    slowFrameStreak--
                    if (slowFrameStreak == 0) renderer.lowDetailMode = false
                }

                val dt = rawSec.coerceIn(0.0, 0.15)
                if (isMenuPreview) {
                    accumulatorSec += dt
                    while (accumulatorSec >= IronEngine.DT) {
                        accumulatorSec -= IronEngine.DT
                        previewTick++
                        renderer.stepVisuals(reducedMotion)
                    }
                } else if (!isPaused) {
                    accumulatorSec += dt
                    while (accumulatorSec >= IronEngine.DT) {
                        accumulatorSec -= IronEngine.DT
                        onStepTick()
                        renderer.stepVisuals(reducedMotion)
                    }
                }
            }
        }

        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        renderer.draw(
            canvas = canvas,
            viewW = width,
            viewH = height,
            topInsetPx = topInsetPx,
            bottomInsetPx = bottomInsetPx,
            leftInsetPx = leftInsetPx,
            rightInsetPx = rightInsetPx,
            isMenuPreview = isMenuPreview,
            state = matchState,
            previewLeftId = previewLeftId,
            previewRightId = previewRightId,
            previewTick = previewTick,
            soundEnabled = soundEnabled,
            reducedMotion = reducedMotion,
            heldControls = controls.heldSet(),
            focusedZoneId = focusedZoneId,
            showTouchControls = showTouchControls && !isPaused,
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isMenuPreview || isPaused) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val pid = event.getPointerId(idx)
                val x = event.getX(idx)
                val y = event.getY(idx)
                val zone = hitTestZone(x, y)
                when (zone?.id) {
                    "pause" -> {
                        controls.clearAll()
                        onTogglePause()
                        return true
                    }
                    "sound" -> {
                        onToggleSound()
                        return true
                    }
                    else -> controls.onPointerDown(pid, zone?.id)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val pid = event.getPointerId(i)
                    val zone = hitTestZone(event.getX(i), event.getY(i))
                    controls.onPointerMove(pid, zone?.id)
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_POINTER_UP -> {
                val pid = event.getPointerId(event.actionIndex)
                controls.onPointerUpOrCancel(pid)
            }
            MotionEvent.ACTION_CANCEL -> {
                controls.clearAll()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun hitTestZone(x: Float, y: Float): IronTouchZone? {
        var best: IronTouchZone? = null
        var bestDist = Float.MAX_VALUE
        for (z in renderer.zones) {
            if (!z.enabled && z.id != "0burst" && z.id != "1burst") continue
            val d = hypot(x - z.cx, y - z.cy)
            if (d <= z.r && d < bestDist) {
                bestDist = d
                best = z
            }
        }
        return best
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isMenuPreview) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_ESCAPE -> {
                    controls.clearAll()
                    onTogglePause()
                    return true
                }
                KeyEvent.KEYCODE_M -> {
                    onToggleSound()
                    return true
                }
            }
        }
        val isVersus = matchState?.mode == IronMode.VERSUS
        if (!isPaused && controls.onKeyDown(keyCode, event.repeatCount > 0, isVersus)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (controls.onKeyUp(keyCode)) return true
        return super.onKeyUp(keyCode, event)
    }
}
