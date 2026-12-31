package com.duelarena.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.duelarena.app.R

private val IntroPaper = Color(0xFFF8EAD6)
private val IntroInk = Color(0xFF1D1A16)
private val IntroVermilion = Color(0xFFC53119)

private fun phase(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
private fun ease(x: Float): Float = 1f - (1f - x) * (1f - x) * (1f - x)

private fun DrawScope.stamp(painter: Painter, x: Float, y: Float, w: Float, h: Float = w, opacity: Float = 1f) {
    if (w <= 0f || h <= 0f || opacity <= 0f) return
    translate(x - w / 2f, y - h / 2f) {
        with(painter) { draw(Size(w, h), alpha = opacity) }
    }
}

/**
 * Official kit `DuelIntro.kt` wired to DuelArena's real drawables (`duel_ring`, `duel_slash_a`,
 * `duel_slash_b`, `duel_wordmark`). Skips instantly on reducedMotion or system animator scale 0.
 */
@Composable
fun DuelIntroOverlay(
    reducedMotion: Boolean,
    isReady: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = "DuelArena",
) {
    val context = LocalContext.current
    val systemAnimDisabled = remember {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val skipMotion = reducedMotion || systemAnimDisabled

    val ring = painterResource(R.drawable.duel_ring)
    val slashA = painterResource(R.drawable.duel_slash_a)
    val slashB = painterResource(R.drawable.duel_slash_b)
    val logo = painterResource(R.drawable.duel_wordmark)

    val timeline = remember { Animatable(0f) }
    val out = remember { Animatable(0f) }
    val finish by rememberUpdatedState(onFinished)
    val canSkip by rememberUpdatedState(isReady)

    LaunchedEffect(skipMotion) {
        if (skipMotion) {
            timeline.snapTo(1140f)
        } else {
            timeline.animateTo(1140f, tween(1140, easing = LinearEasing))
        }
    }

    LaunchedEffect(isReady, skipMotion) {
        if (isReady) {
            if (!skipMotion) {
                // Wait briefly until timeline finishes painting before wiping out cleanly
                while (timeline.value < 1135f) {
                    kotlinx.coroutines.delay(24L)
                }
                out.animateTo(1f, tween(320, easing = LinearEasing))
            }
            finish()
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = "$label intro. Tap to skip." }
            .pointerInput(Unit) { detectTapGestures { if (canSkip) finish() } },
    ) {
        val w = size.width
        val h = size.height
        val u = minOf(w / 390f, h / 800f, 1.5.dp.toPx())
        val cx = w * 0.5f
        val cy = h * 0.5f - 76f * u
        val r = 64f * u
        val t = timeline.value
        val q = out.value
        val edge = -w * 0.38f + (1.49f * w + h * 0.275f) * q * q * (3f - 2f * q)
        val path = Path().apply {
            moveTo(edge, 0f)
            lineTo(w + 1f, 0f)
            lineTo(w + 1f, h)
            lineTo(edge - h * 0.275f, h)
            close()
        }
        clipPath(path) {
            drawRect(IntroPaper)
            val p = phase(t, 0f, 490f)
            if (p > 0f) {
                val sweep = 360f * (1f - (1f - p) * (1f - p))
                val mask = Path().apply {
                    moveTo(cx, cy)
                    arcTo(Rect(cx - 2f * r, cy - 2f * r, cx + 2f * r, cy + 2f * r), -101f, sweep, false)
                    close()
                }
                if (sweep >= 359.9f) stamp(ring, cx, cy, r * 2f)
                else clipPath(mask) { stamp(ring, cx, cy, r * 2f) }
            }
            fun slash(painter: Painter, fraction: Float) {
                if (fraction > 0f) {
                    clipRect(cx - r, cy - r, cx - r + 2f * r * fraction, cy + r) {
                        stamp(painter, cx, cy, r * 2f)
                    }
                }
            }
            slash(slashA, phase(t, 355f, 490f))
            slash(slashB, phase(t, 475f, 610f))
            val a = ease(phase(t, 485f, 810f))
            stamp(logo, cx, cy + (112f + 12f * (1f - a)) * u, 256f * u, 256f * u * 58f / 333f, a)
            val y = h * 0.5f + 304f * u
            repeat(5) { j ->
                val sz = 12.2f * u * ease(phase(t, 190f + 153f * j, 285f + 153f * j))
                stamp(ring, cx + (j - 2) * 24f * u, y, sz)
            }
            if (t > 950f) {
                val x = cx - 65f * u
                drawLine(IntroVermilion, Offset(x, y), Offset(x + 130f * u * ease(phase(t, 950f, 1140f)), y), 1.5f * u)
            }
        }
        if (q > 0f && q < 1f) {
            fun stripe(x: Float, width: Float, colour: Color) {
                drawPath(
                    Path().apply {
                        moveTo(x, 0f)
                        lineTo(x + width, 0f)
                        lineTo(x + width - 0.275f * h, h)
                        lineTo(x - 0.275f * h, h)
                        close()
                    },
                    colour,
                )
            }
            stripe(edge - 8f * u, 108f * u, IntroInk)
            stripe(edge + 92f * u, 22f * u, IntroVermilion)
        }
    }
}
