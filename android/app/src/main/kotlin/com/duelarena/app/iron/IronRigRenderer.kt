package com.duelarena.app.iron

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.duelarena.core.IronEngine
import com.duelarena.core.IronFighterState
import com.duelarena.core.IronPose
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Articulated multi-part mecha renderer matching `iron/rig.js`.
 * Solves two-link IK joints (hip->knee->ankle, shoulder->elbow->wrist) dynamically
 * using pre-allocated Paint, Path, and Shader instances to avoid per-frame GC churn.
 */
class IronRigRenderer(
    private val displayTypeface: Typeface,
) {
    private data class CoatPalette(
        val base: Int,
        val hi: Int,
        val lo: Int,
        val shade: Int,
        val lit: Int,
        val trim: Int,
        val litRgb: Int,
    )

    private val coats = arrayOf(
        CoatPalette(0xFFFF492B.toInt(), 0xFFFF9B56.toInt(), 0xFFAA201B.toInt(), 0xFF611C22.toInt(), 0xFFFFCC6B.toInt(), 0xFFFCE8B8.toInt(), 0x00FFCC6B),
        CoatPalette(0xFFFFB429.toInt(), 0xFFFFE39B.toInt(), 0xFFC05D18.toInt(), 0xFF723419.toInt(), 0xFFFF7134.toInt(), 0xFF343B42.toInt(), 0x00FF7134),
        CoatPalette(0xFF19A198.toInt(), 0xFF94EACF.toInt(), 0xFF136268.toInt(), 0xFF133642.toInt(), 0xFF89FFF4.toInt(), 0xFFFFE8BE.toInt(), 0x0089FFF4),
    )

    private val colInk = 0xFF111721.toInt()
    private val colSteel = 0xFF576674.toInt()
    private val colGlint = 0xFFFFE2A1.toInt()
    private val colWhite = 0xFFFFF3D4.toInt()
    private val colJet = 0xFF222B37.toInt()
    private val colDark = 0xFF10131C.toInt()

    private val radToDeg = (180.0 / PI).toFloat()

    // Reusable Canvas primitives
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = displayTypeface
        textAlign = Paint.Align.CENTER
    }
    private val polyPath = Path()
    private val arcOval = RectF()
    private val shaderMat = Matrix()

    // Cached unit radial gradients per coat glow + flash color (zero per-frame shader creation)
    private val unitGlowShaders: Array<RadialGradient> = coats.map { c ->
        RadialGradient(0f, 0f, 1f, 0xAA000000.toInt() or c.litRgb, c.litRgb, Shader.TileMode.CLAMP)
    }.toTypedArray()
    private val flashGlowShader = RadialGradient(0f, 0f, 1f, 0xAAFFF4CD.toInt(), 0x00FFF4CD, Shader.TileMode.CLAMP)

    // Pre-allocated scratch points for IK joint resolution
    private val tmpJoint = FloatArray(2)
    private val ptHip = FloatArray(2)
    private val ptKnee = FloatArray(2)
    private val ptLeftFoot = FloatArray(2)
    private val ptRightFoot = FloatArray(2)
    private val ptFrontShoulder = FloatArray(2)
    private val ptBackShoulder = FloatArray(2)
    private val ptLeadHand = FloatArray(2)
    private val ptRearHand = FloatArray(2)
    private val ptElbow = FloatArray(2)

    private var currentAlphaFactor = 1f

    private fun applyAlpha(argb: Int): Int {
        if (currentAlphaFactor >= 0.999f) return argb
        val a = ((Color.alpha(argb) * currentAlphaFactor).toInt()).coerceIn(0, 255)
        return (a shl 24) or (argb and 0x00FFFFFF)
    }

    private fun drawPoly(g: Canvas, fillCol: Int, borderW: Float, vararg pts: Float) {
        if (pts.size < 4) return
        polyPath.rewind()
        polyPath.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) {
            polyPath.lineTo(pts[i], pts[i + 1])
            i += 2
        }
        polyPath.close()
        if (fillCol != 0) {
            fillPaint.color = applyAlpha(fillCol)
            g.drawPath(polyPath, fillPaint)
        }
        if (borderW > 0f) {
            strokePaint.color = applyAlpha(colInk)
            strokePaint.strokeWidth = borderW
            strokePaint.strokeJoin = Paint.Join.ROUND
            strokePaint.strokeCap = Paint.Cap.ROUND
            g.drawPath(polyPath, strokePaint)
        }
    }

    private fun p(g: Canvas, fillCol: Int, vararg pts: Float) = drawPoly(g, fillCol, 0f, *pts)
    private fun a(g: Canvas, fillCol: Int, vararg pts: Float) = drawPoly(g, fillCol, 2.6f, *pts)

    private fun line(g: Canvas, col: Int, w: Float, vararg pts: Float) {
        if (pts.size < 4) return
        strokePaint.color = applyAlpha(col)
        strokePaint.strokeWidth = w
        strokePaint.strokeJoin = Paint.Join.ROUND
        strokePaint.strokeCap = Paint.Cap.ROUND
        polyPath.rewind()
        polyPath.moveTo(pts[0], pts[1])
        var i = 2
        while (i < pts.size) {
            polyPath.lineTo(pts[i], pts[i + 1])
            i += 2
        }
        g.drawPath(polyPath, strokePaint)
    }

    private fun dot(g: Canvas, x: Float, y: Float, rx: Float, col: Int, ry: Float = rx) {
        fillPaint.color = applyAlpha(col)
        arcOval.set(x - rx, y - ry, x + rx, y + ry)
        g.drawOval(arcOval, fillPaint)
    }

    private fun ring(g: Canvas, x: Float, y: Float, r: Float, col: Int, w: Float, startRad: Float = 0f, endRad: Float = (PI * 2.0).toFloat()) {
        strokePaint.color = applyAlpha(col)
        strokePaint.strokeWidth = w
        arcOval.set(x - r, y - r, x + r, y + r)
        g.drawArc(arcOval, startRad * radToDeg, (endRad - startRad) * radToDeg, false, strokePaint)
    }

    private fun bolt(g: Canvas, x: Float, y: Float, r: Float = 3f) {
        dot(g, x, y, r, colInk)
        dot(g, x, y, r * 0.64f, 0xFFADB0AC.toInt())
        line(g, colInk, 0.9f, x - r * 0.34f, y + r * 0.33f, x + r * 0.34f, y - r * 0.33f)
    }

    private fun joint(g: Canvas, x: Float, y: Float, r: Float) {
        dot(g, x, y, r + 1f, colDark)
        dot(g, x, y, r - 2f, colSteel)
        dot(g, x + 1f, y + 1f, max(1f, r - 4f), colJet)
        ring(g, x, y, max(1f, r - 2f), 0xFFCAB496.toInt(), 1.4f, 3.35f, 5.45f)
        dot(g, x, y, r * 0.52f, colInk)
        dot(g, x, y, r * 0.33f, 0xFF97A3A4.toInt())
        dot(g, x + 1f, y, r * 0.22f, colJet)
    }

    private fun light(g: Canvas, x: Float, y: Float, r: Float, shaderIdx: Int) {
        if (r <= 1f) return
        val baseShader = if (shaderIdx < 0) flashGlowShader else unitGlowShaders[shaderIdx.coerceIn(0, 2)]
        shaderMat.setScale(r, r)
        shaderMat.postTranslate(x, y)
        baseShader.setLocalMatrix(shaderMat)
        glowPaint.shader = baseShader
        glowPaint.alpha = (currentAlphaFactor * 255f).toInt().coerceIn(0, 255)
        arcOval.set(x - r, y - r, x + r, y + r)
        g.drawOval(arcOval, glowPaint)
    }

    private fun beam(g: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, w: Float) {
        line(g, colInk, w + 4f, x0, y0, x1, y1)
        line(g, colSteel, w, x0, y0, x1, y1)
        line(g, 0xFFC4C6B3.toInt(), w * 0.27f, x0 - 1f, y0 - 1f, x1 - 1f, y1 - 1f)
    }

    private fun pivotTo(g: Canvas, ax: Float, ay: Float, bx: Float, by: Float, f: Float, r: Float = 1f) {
        val dx = bx - ax
        val dy = by - ay
        val n = hypot(dx, dy)
        g.save()
        g.translate(ax, ay)
        val ang = atan2(dy, dx) * radToDeg
        if (ang != 0f) g.rotate(ang)
        g.scale(n / f, r)
    }

    private fun solveLink(ax: Float, ay: Float, bx: Float, by: Float, f: Float, l: Float, sgn: Float, out: FloatArray) {
        val x = bx - ax
        val y = by - ay
        val n = max(1f, hypot(x, y))
        val u = ((f * f - l * l + n * n) / (2f * n)).coerceIn(0f, f)
        val v = sqrt(max(0f, f * f - u * u)) * sgn
        out[0] = ax + (x * u - y * v) / n
        out[1] = ay + (y * u + x * v) / n
    }

    private fun cap(g: Canvas, label: String, dir: Int, x: Float, y: Float, size: Float, col: Int) {
        g.save()
        g.translate(x, y)
        g.scale(dir.toFloat(), 1f)
        textPaint.color = applyAlpha(col)
        textPaint.textSize = size
        val fm = textPaint.fontMetrics
        g.drawText(label, 0f, -(fm.ascent + fm.descent) * 0.5f, textPaint)
        g.restore()
    }

    private fun drawLeg(g: Canvas, n: Int, hip: FloatArray, foot: FloatArray, far: Boolean, bend: Float) {
        val m = coats[n]
        solveLink(hip[0], hip[1], foot[0], foot[1], 53f, 59f, -1f, ptKnee)
        ptKnee[0] += bend

        // Upper thigh
        pivotTo(g, hip[0], hip[1], ptKnee[0], ptKnee[1], 57f)
        a(g, colJet, -4f, -16f, 31f, -20f, 53f, -12f, 54f, 15f, 16f, 19f, -5f, 12f)
        p(g, 0xFF46505B.toInt(), 7f, 4f, 49f, 7f, 47f, 14f, 13f, 16f)
        for (i in 0..2) line(g, 0xFF9DA8A2.toInt(), 2f, 11f + i * 6f, -12f, 13f + i * 6f, 5f)
        beam(g, 8f, -16f, 53f, -9f, 6f)
        a(g, if (far) m.lo else m.base, 3f, -18f, 22f, -23f, 40f, -18f, 38f, 8f, 28f, 14f, 4f, 12f)
        p(g, if (far) m.shade else m.lo, 4f, 3f, 39f, -2f, 36f, 9f, 25f, 13f, 6f, 10f)
        p(g, if (far) m.base else m.hi, 5f, -17f, 24f, -21f, 36f, -17f, 14f, -14f)
        line(g, colInk, 2f, 32f, -16f, 30f, -4f, 35f, 1f)
        bolt(g, 14f, 2f, 2.4f)
        g.restore()

        // Lower shin
        pivotTo(g, ptKnee[0], ptKnee[1], foot[0], foot[1], 58f)
        a(g, colSteel, -1f, -13f, 36f, -19f, 58f, -13f, 62f, 14f, 19f, 19f, 0f, 13f)
        beam(g, 4f, 9f, 58f, 11f, 6f)
        a(g, if (far) m.lo else m.base, 2f, -17f, 15f, -23f, 35f, -21f, 51f, -14f, 48f, 12f, 28f, 19f, 11f, 16f)
        p(g, m.shade, 13f, 7f, 32f, 1f, 46f, -14f, 49f, -9f, 47f, 12f, 28f, 17f, 13f, 14f)
        p(g, if (far) m.base else m.hi, 11f, -18f, 17f, -22f, 35f, -19f, 43f, -14f, 25f, -15f)
        p(g, if (n == 1) colInk else m.trim, 23f, -20f, 28f, -20f, 32f, -1f, 28f, 4f, 26f, -7f)
        for (i in 0..2) line(g, colInk, 2f, 32f + i * 4f, 8f - i * 1.5f, 36f + i * 4f, 11f - i * 1.5f)
        bolt(g, 17f, -8f)
        g.restore()

        // Knee shield
        joint(g, ptKnee[0], ptKnee[1], 16f)
        g.save()
        g.translate(ptKnee[0], ptKnee[1])
        g.rotate(-0.15f * radToDeg)
        a(g, if (far) m.lo else m.base, -8f, -14f, 8f, -20f, 22f, -14f, 23f, 1f, 15f, 15f, -5f, 12f, -11f, 3f)
        p(g, m.hi, -6f, -12f, 8f, -18f, 21f, -13f, 11f, -11f, 0f, -8f)
        p(g, m.shade, -6f, 6f, 9f, 5f, 20f, -2f, 15f, 13f, -4f, 10f)
        if (n == 1) p(g, colInk, 3f, -10f, 9f, -12f, 15f, 3f, 10f, 4f)
        bolt(g, -3f, -1f)
        g.restore()

        // Ankle & boot
        g.save()
        g.translate(foot[0], foot[1])
        g.scale(if (n == 1) 1.09f else 1f, 1f)
        joint(g, 0f, -3f, 14f)
        a(g, colInk, -22f, -6f, 0f, -12f, 13f, -9f, 33f, 0f, 40f, 10f, 39f, 15f, -22f, 15f, -25f, 7f)
        a(g, if (far) m.shade else m.lo, -23f, 4f, -17f, -7f, 1f, -11f, 16f, -7f, 34f, 0f, 38f, 8f, 5f, 10f, -23f, 9f)
        p(g, if (far) m.lo else m.base, 1f, -7f, 18f, -5f, 33f, 1f, 35f, 7f, 12f, 6f)
        line(g, m.hi, 2f, 7f, -7f, 20f, -4f, 33f, 1f)
        line(g, colDark, 2f, 8f, -3f, 13f, 8f)
        line(g, colDark, 2f, -8f, -7f, -4f, 8f)
        line(g, 0xFF8A8D83.toInt(), 1.6f, -20f, 11f, 34f, 11f)
        bolt(g, -15f, 1f)
        g.restore()
    }

    fun drawHelmet(g: Canvas, id: Int, dir: Int, flash: Int = 0) {
        val m = coats[id]
        when (id) {
            0 -> {
                a(g, m.base, -27f, -12f, -18f, -27f, 7f, -30f, 24f, -22f, 30f, -5f, 26f, 9f, 15f, 23f, -2f, 25f, -24f, 11f)
                p(g, m.lo, -25f, -10f, -11f, -23f, -6f, -7f, -10f, 16f, -23f, 9f)
                p(g, m.hi, -17f, -25f, 7f, -28f, 22f, -21f, 4f, -22f, -4f, -20f)
                p(g, colWhite, -10f, -26f, -2f, -28f, 11f, -26f, 17f, -12f, 8f, -9f, 3f, -22f)
                line(g, m.shade, 2f, 10f, -27f, 17f, -12f, 29f, -7f)
                a(g, colDark, -5f, -8f, 17f, -10f, 33f, -7f, 27f, 9f, 5f, 10f, -5f, 4f)
                p(g, 0xFF7C3429.toInt(), 0f, -6f, 18f, -7f, 30f, -6f, 22f, 5f, 8f, 5f)
                p(g, m.lit, 0f, -5f, 29f, -5f, 25f, -1f, 9f, 3f)
                line(g, 0xFFFFFCE4.toInt(), 2.5f, 3f, -4f, 26f, -4f)
                a(g, colSteel, -6f, 3f, 4f, 4f, 14f, 11f, 26f, 8f, 25f, 19f, 18f, 25f, 6f, 24f, -6f, 14f)
                p(g, 0xFFCAC6B1.toInt(), 15f, 12f, 25f, 10f, 24f, 17f, 15f, 20f)
                for (j in 0..2) line(g, colInk, 1.7f, j * 4f, 9f + j * 2f, j * 4f, 15f + j * 2f)
                joint(g, -16f, 1f, 11f)
                dot(g, -16f, 1f, 4f, m.lo)
                line(g, colInk, 3f, -22f, -6f, -29f, -23f, -25f, -26f)
                line(g, colGlint, 1.3f, -22f, -7f, -28f, -22f)
            }
            1 -> {
                a(g, colSteel, -29f, -15f, -15f, -26f, 16f, -25f, 27f, -17f, 30f, 11f, 16f, 23f, -20f, 20f, -29f, 7f)
                a(g, m.base, -32f, -14f, -21f, -27f, 19f, -27f, 32f, -16f, 31f, -9f, -22f, -7f)
                p(g, m.hi, -20f, -26f, 17f, -26f, 26f, -19f, -25f, -20f)
                p(g, m.lo, -29f, -14f, -14f, -18f, -9f, -8f, -26f, -8f)
                p(g, colInk, -6f, -25f, 1f, -25f, 10f, -10f, 3f, -9f)
                a(g, colDark, -18f, -8f, 31f, -10f, 30f, 7f, -10f, 12f)
                dot(g, 12f, 0f, 11f, 0xFF5E231E.toInt())
                ring(g, 12f, 0f, 9f, m.lit, 3f)
                dot(g, 12f, 0f, 5f, 0xFFFFED94.toInt())
                dot(g, 11f, 0f, 3f, colWhite)
                a(g, m.lo, -13f, 9f, 2f, 6f, 26f, 5f, 30f, 18f, 20f, 26f, 0f, 26f, -10f, 19f)
                p(g, m.base, 1f, 10f, 26f, 7f, 27f, 17f, 20f, 22f, 6f, 22f)
                for (i in 0..3) line(g, colInk, 2.8f, 5f + i * 5f, 11f, 7f + i * 5f, 18f)
                joint(g, -22f, 3f, 12f)
                bolt(g, -21f, -15f)
                bolt(g, 21f, -15f)
            }
            else -> {
                a(g, m.base, -32f, -12f, -19f, -27f, 9f, -31f, 29f, -14f, 24f, 6f, 10f, 25f, -11f, 19f, -24f, 8f)
                a(g, m.trim, -20f, -13f, -38f, -38f, 9f, -26f, 31f, -14f, 37f, -9f, 11f, -11f, -3f, -8f)
                p(g, 0xFF999B89.toInt(), -30f, -31f, -13f, -23f, 8f, -18f, 22f, -12f, -5f, -11f, -18f, -16f)
                a(g, colDark, -10f, -8f, 36f, -10f, 17f, 9f, 2f, 12f, -13f, 2f)
                p(g, m.lit, -3f, -6f, 28f, -8f, 16f, -1f, 6f, 2f)
                line(g, colWhite, 2f, 4f, -5f, 25f, -7f)
                a(g, m.base, -13f, 3f, 3f, 4f, 16f, 9f, 29f, 1f, 21f, 18f, 10f, 26f, -10f, 15f)
                p(g, m.hi, 1f, 6f, 16f, 11f, 25f, 7f, 12f, 19f)
                joint(g, -19f, 2f, 10f)
                p(g, m.hi, -17f, -4f, -39f, -16f, -31f, -3f, -19f, 4f)
                line(g, colDark, 2f, 0f, 12f, 10f, 20f, 13f, 20f)
            }
        }
        light(g, if (id == 1) 12f else 16f, -3f, if (flash > 0) 29f else 16f, id)
        @Suppress("UNUSED_VARIABLE") val unusedDir = dir
    }

    private fun drawBody(g: Canvas, n: Int, dir: Int, amount: Float, guard: Float) {
        val m = coats[n]
        g.save()
        g.scale(if (n == 1) 1.12f else if (n == 2) 0.9f else 1f, 1f)
        if (n == 1) {
            for (x in intArrayOf(-56, -41)) {
                val xf = x.toFloat()
                a(g, colJet, xf, -21f, xf + 11f, -25f, xf + 9f, -69f, xf - 4f, -69f)
                line(g, colSteel, 3f, xf + 1f, -62f, xf + 3f, -31f)
                line(g, colGlint, 3f, xf - 3f, -68f, xf + 9f, -68f)
            }
        }
        if (n == 2) {
            a(g, m.trim, -29f, -30f, -82f, -69f, -67f, -31f, -39f, 1f)
            a(g, m.lo, -44f, -20f, -84f, -35f, -66f, -12f, -48f, -6f)
        }
        a(g, colSteel, -47f, -33f, -54f, -28f, -57f, 18f, -29f, 33f, 8f, 23f, 11f, -33f)
        for (i in 0..3) line(g, colInk, 4f, -49f, -17f + i * 8f, -34f, -15f + i * 8f)
        a(g, colInk, -16f, -21f, -11f, -53f, 21f, -54f, 25f, -16f)
        for (i in 0..2) line(g, colSteel, 4f, -9f, -46f + i * 6f, 23f, -48f + i * 6f)

        g.save()
        g.translate(11f + amount * 8f, -54f + guard * 6f)
        g.rotate((-0.09f + amount * 0.13f) * radToDeg)
        drawHelmet(g, n, dir)
        g.restore()

        a(g, m.shade, -45f, -25f, -26f, -36f, 17f, -30f, 42f, -28f, 57f, -7f, 45f, 23f, 20f, 45f, -14f, 42f, -37f, 26f, -45f, 2f)
        a(g, m.base, -40f, -28f, -25f, -38f, 4f, -31f, 39f, -30f, 57f, -8f, 45f, 15f, 19f, 26f, -6f, 20f, -37f, 8f)
        p(g, m.lo, -36f, -26f, -21f, -17f, 1f, -7f, 8f, 19f, -10f, 19f, -35f, 7f)
        p(g, m.hi, -27f, -36f, 4f, -29f, 39f, -28f, 49f, -14f, 16f, -20f, -6f, -22f)
        p(g, m.shade, 15f, 12f, 46f, 2f, 54f, -7f, 44f, 14f, 19f, 24f, 0f, 18f)
        p(g, if (n == 1) colJet else m.trim, -12f, -24f, 15f, -17f, 45f, -21f, 48f, -15f, 18f, -6f)
        line(g, colInk, 1.8f, -11f, -23f, 18f, -5f, 47f, -13f)
        a(g, colInk, 5f, 1f, 17f, -8f, 35f, -7f, 41f, 1f, 34f, 15f, 19f, 20f, 8f, 13f)
        dot(g, 24f, 5f, 11f, colSteel)
        dot(g, 24f, 5f, 9f, colDark)
        ring(g, 24f, 5f, 7f, m.lit, 2.5f)
        dot(g, 24f, 5f, 4f, 0xFFFFF6B5.toInt())
        light(g, 24f, 5f, 13f, n)
        for (i in 0..2) line(g, colDark, 3f, -6f, -10f + i * 6f, 2f, -6f + i * 6f)
        a(g, colJet, -18f, 25f, 6f, 23f, 19f, 29f, 40f, 20f, 30f, 38f, 14f, 44f, -12f, 40f)
        p(g, colSteel, 0f, 26f, 16f, 32f, 34f, 25f, 26f, 34f, 16f, 38f, 0f, 32f)
        bolt(g, 42f, -6f)
        bolt(g, 4f, -22f, 2f)
        g.restore()
    }

    private fun drawShoulder(g: Canvas, n: Int, dir: Int, far: Boolean) {
        val m = coats[n]
        val r = if (far) 0.9f else 1f
        g.save()
        g.scale(r * (if (n == 1) 1.17f else if (n == 2) 0.89f else 1f), r)
        joint(g, 0f, 0f, 28f)
        if (n == 2) {
            a(g, m.base, -39f, 2f, -60f, -40f, -8f, -30f, 23f, -16f, 29f, 6f, 4f, 25f, -23f, 14f)
            p(g, m.trim, -55f, -37f, -9f, -28f, 20f, -15f, -2f, -14f)
            p(g, m.hi, -49f, -30f, -14f, -17f, 15f, -13f, 16f, -8f, -19f, -11f)
            p(g, m.shade, -37f, 1f, -25f, -5f, -1f, 12f, 25f, 6f, 4f, 23f, -21f, 13f)
        } else {
            a(g, if (far) m.lo else m.base, -36f, 13f, -34f, -14f, -19f, -31f, 9f, -35f, 28f, -20f, 31f, 3f, 21f, 19f, -2f, 26f, -25f, 23f)
            p(g, if (far) m.base else m.hi, -32f, -14f, -18f, -29f, 8f, -33f, 23f, -20f, 4f, -24f, -20f, -19f)
            p(g, m.lo, -32f, -12f, -24f, -13f, -23f, 7f, -9f, 18f, 20f, 11f, 27f, 2f, 20f, 18f, -2f, 24f, -24f, 21f, -34f, 12f)
            p(g, m.shade, -31f, 11f, -15f, 17f, 17f, 13f, 5f, 20f, -10f, 22f, -25f, 20f)
            p(g, if (n == 1) colInk else m.trim, -9f, -30f, -1f, -32f, 22f, -17f, 26f, -8f, 18f, -10f)
            if (n == 1) {
                a(g, colSteel, -41f, -21f, -24f, -39f, 9f, -41f, 22f, -32f, -18f, -30f, -35f, -12f)
                for (j in 0..2) line(g, colGlint, 2f, -20f + 8f * j, -36f, -15f + 8f * j, -36f)
            }
        }
        line(g, colInk, 1.6f, -21f, -16f, 1f, -20f, 18f, -9f, 18f, 7f, 7f, 13f, -12f, 13f, -23f, 3f, -23f, -7f)
        cap(g, IronEngine.roster[n].serial, dir, -2f, -2f, 23f, if (n == 1) colInk else colWhite)
        bolt(g, -28f, 7f, 2.4f)
        bolt(g, 21f, 5f, 2.5f)
        g.restore()
    }

    private fun drawFist(g: Canvas, n: Int, far: Boolean, charged: Boolean) {
        val m = coats[n]
        val size = if (n == 1) 1.11f else if (n == 2) 0.9f else 1f
        g.save()
        g.scale(size, size)
        a(g, colInk, -22f, -15f, -5f, -24f, 15f, -22f, 27f, -10f, 25f, 11f, 17f, 21f, -13f, 21f, -21f, 10f)
        for (k in 0..3) {
            val y = (-23 + k * 11).toFloat()
            a(g, if (k == 3) colJet else colSteel, 3f, y + 1f, 20f, y, 26f, y + 4f, 26f, y + 10f, 8f, y + 10f, 0f, y + 7f)
            p(g, if (k == 3) 0xFF64717C.toInt() else 0xFFCCC9B6.toInt(), 7f, y + 2f, 20f, y + 1f, 23f, y + 4f, 10f, y + 4f)
        }
        a(g, if (far) m.lo else m.base, -22f, -15f, -7f, -27f, 12f, -23f, 18f, -11f, 14f, 13f, 3f, 21f, -15f, 17f, -25f, 8f)
        p(g, m.hi, -20f, -14f, -6f, -25f, 10f, -21f, 14f, -14f, -4f, -17f)
        p(g, m.shade, -22f, -2f, -11f, 4f, 12f, 1f, 12f, 12f, 4f, 18f, -12f, 16f, -22f, 7f)
        p(g, m.trim, -16f, -10f, -9f, -15f, 8f, -11f, 8f, -6f, -6f, -8f, -11f, -4f)
        a(g, colJet, -10f, 8f, -1f, 4f, 12f, 7f, 15f, 18f, 5f, 23f, -7f, 20f)
        line(g, colSteel, 3f, -5f, 11f, 7f, 11f, 9f, 17f)
        if (n == 2) {
            a(g, m.trim, -15f, -23f, 1f, -30f, 39f, -26f, 12f, -19f)
            line(g, m.hi, 2f, 2f, -27f, 30f, -26f)
        }
        bolt(g, -9f, 0f, 2.6f)
        if (charged) {
            light(g, 19f, -2f, 37f, n)
            line(g, colWhite, 2f, 20f, -21f, 27f, -15f, 28f, 9f)
        }
        g.restore()
    }

    private fun drawArm(g: Canvas, n: Int, dir: Int, start: FloatArray, hand: FloatArray, far: Boolean, rotRad: Float, charged: Boolean) {
        val m = coats[n]
        solveLink(start[0], start[1], hand[0], hand[1], 59f, 65f, 1f, ptElbow)
        val fat = if (n == 1) 1.13f else if (n == 2) 0.89f else 1f

        pivotTo(g, start[0], start[1], ptElbow[0], ptElbow[1], 58f, fat)
        a(g, colJet, -2f, -17f, 24f, -20f, 53f, -15f, 62f, 3f, 51f, 17f, 25f, 18f, 0f, 12f)
        beam(g, 5f, -13f, 52f, -11f, 6f)
        beam(g, 8f, 13f, 55f, 9f, 5f)
        for (k in 0..3) line(g, 0xFF8D989C.toInt(), 2f, 21f + 6f * k, -6f, 21f + 6f * k, 6f)
        a(g, if (far) m.shade else m.lo, 19f, -14f, 32f, -19f, 44f, -15f, 40f, 9f, 26f, 15f, 16f, 8f)
        p(g, m.base, 21f, -13f, 39f, -16f, 30f, 6f, 19f, 7f)
        g.restore()
        joint(g, ptElbow[0], ptElbow[1], 17f)

        fun drawShoulderHere() {
            g.save()
            g.translate(start[0], start[1])
            g.rotate(rotRad * radToDeg)
            drawShoulder(g, n, dir, far)
            g.restore()
        }
        if (!far) drawShoulderHere()

        pivotTo(g, ptElbow[0], ptElbow[1], hand[0], hand[1], 65f, fat)
        a(g, colSteel, 2f, -14f, 49f, -20f, 62f, -13f, 66f, 14f, 19f, 16f, 2f, 10f)
        beam(g, 6f, -9f, 59f, -12f, 5f)
        beam(g, 6f, 8f, 60f, 14f, 6f)
        a(g, if (far) m.lo else m.base, 10f, -17f, 32f, -25f, 54f, -24f, 60f, -17f, 60f, 15f, 47f, 23f, 22f, 20f, 10f, 9f)
        p(g, if (far) m.lo else m.hi, 13f, -16f, 32f, -23f, 54f, -22f, 57f, -17f, 32f, -16f, 12f, -10f)
        p(g, if (far) m.shade else m.lo, 12f, -1f, 30f, 8f, 58f, 5f, 58f, 14f, 47f, 21f, 23f, 18f, 12f, 9f)
        p(g, m.shade, 22f, 12f, 44f, 13f, 58f, 10f, 47f, 20f, 27f, 18f)
        p(g, if (n == 1) colInk else m.trim, 37f, -23f, 46f, -23f, 43f, -7f, 48f, 20f, 40f, 20f, 34f, -5f)
        for (j in 0..2) line(g, colInk, 2.7f, 17f + j * 5f, -8f, 20f + j * 5f, 2f)
        if (n == 1) p(g, colInk, 27f, -20f, 31f, -22f, 28f, -8f, 25f, -10f)
        line(g, colGlint, 1.3f, 13f, -15f, 27f, -19f)
        bolt(g, 19f, 10f, 2.4f)
        bolt(g, 50f, 9f, 2.5f)
        g.restore()

        if (far) drawShoulderHere()
        g.save()
        g.translate(hand[0], hand[1])
        val handAng = atan2(hand[1] - ptElbow[1], hand[0] - ptElbow[0]).coerceIn(-1.24f, 0.8f) * 0.71f
        g.rotate(handAng * radToDeg)
        drawFist(g, n, far, charged)
        g.restore()
    }

    fun drawPose(
        g: Canvas,
        guy: IronFighterState,
        clockTick: Int,
        dist: Double = 290.0,
        downAgeOverride: Int? = null,
    ) {
        val n = guy.id
        val d = guy.dir
        val mode = guy.pose
        val age = downAgeOverride ?: guy.age
        val atk = guy.attack

        var prep = 0f
        var throwing = 0f
        var power = 0f
        if (atk != null) {
            val w = atk.windup.toFloat()
            val act = atk.active.toFloat()
            val rec = atk.recovery.toFloat()
            val ageF = age.toFloat()
            prep = sin(PI * (ageF / w).coerceIn(0f, 1f)).toFloat()
            power = ((ageF / (w - 2f)).coerceIn(0f, 1f)) * (1f - ((ageF - w - act) / rec).coerceIn(0f, 1f))
            val phase = if (n == 2 && mode == IronPose.BURST && age >= atk.windup) ((age - atk.windup) % 7).toFloat() else 0f
            throwing = (((ageF - w * 0.51f) / (w * 0.49f)).coerceIn(0f, 1f)) *
                (1f - ((ageF - w - act * 0.72f) / (rec * 0.64f)).coerceIn(0f, 1f))
            if (n == 2 && mode == IronPose.BURST && age >= atk.windup && age < atk.windup + atk.active) {
                throwing = 0.5f + 0.5f * ((5f - phase) * 0.42f).coerceIn(0f, 1f)
            }
        }

        val guarding = if (mode == IronPose.GUARD) ((age + 1) * 0.32f).coerceIn(0f, 1f) else 0f
        val fall = if (mode == IronPose.DOWN) (age / 29f).coerceIn(0f, 1f) else 0f
        val win = if (mode == IronPose.WIN) (age / 25f).coerceIn(0f, 1f) else 0f
        val hurt = if (mode == IronPose.HIT) (guy.hurt / 10f).coerceIn(0f, 1f) else 0f
        val heavy = mode == IronPose.HEAVY || (mode == IronPose.BURST && (n != 2 || age in 17..23))
        val drive = if (heavy) throwing else 0f
        val poke = if (heavy) 0f else throwing
        val swing = sin(clockTick * 0.087 + guy.i * 2.7).toFloat()
        val walking = abs(guy.walk).toFloat() * (if (atk != null) 0f else 1f)
        val step = sin(guy.pace).toFloat() * walking
        val legLift = cos(guy.pace).toFloat() * walking
        val hipShift = throwing * 12f - prep * 10f - hurt * 11f
        val lowerY = -117f + (if (n == 1) 3f else if (n == 2) 2f else 0f) + abs(step) * 5f + swing * 2f + prep * 9f - drive * 5f + guarding * 6f - win * 5f
        val torsoX = hipShift + 1f + poke * 10f + drive * 27f + guarding * 5f - prep * 12f - hurt * 18f
        val torsoY = lowerY - 64f + drive * 4f + prep * 5f + cos(clockTick * 0.10).toFloat() * 1.2f
        val torsoR = 0.04f + 0.012f * swing + drive * 0.26f - guarding * 0.02f - prep * 0.22f - hurt * 0.35f - win * 0.1f
        val aim = (dist.toFloat() - 58f).coerceIn(92f, 172f)

        ptLeadHand[0] = 94f + poke * (aim - 94f) + drive * -29f + prep * (if (heavy) 8f else -21f) - guarding * 32f + hipShift * 0.72f + hurt * 4f
        ptLeadHand[1] = -178f + 3f * swing - 28f * poke - guarding * 29f + hurt * 42f - win * 67f + prep * 9f
        ptRearHand[0] = 36f + drive * (aim - 34f) + poke * -30f + prep * (if (heavy) -65f else 0f) + guarding * 4f + hurt * -65f + hipShift * 0.6f - (if (win > 0f) win * 88f else 0f)
        ptRearHand[1] = -158f - 3f * swing - 42f * drive + prep * (if (n == 1 && mode == IronPose.BURST) -90f else 38f) - guarding * 56f + hurt * 48f - win * 95f

        ptFrontShoulder[0] = torsoX + 33f - drive * 22f
        ptFrontShoulder[1] = torsoY - 5f + hurt * 6f
        ptBackShoulder[0] = torsoX - 32f + drive * 38f
        ptBackShoulder[1] = torsoY - 4f + drive * 3f

        ptLeftFoot[0] = -64f - step * 25f - throwing * 5f
        ptLeftFoot[1] = -15f - max(0f, -legLift) * 14f + throwing * -5f
        ptRightFoot[0] = 51f + step * 21f + throwing * 6f - 17f * ((211f - dist.toFloat()) / 50f).coerceIn(0f, 1f)
        ptRightFoot[1] = -15f - max(0f, legLift) * 14f

        val m = coats[n]
        currentAlphaFactor = 1f
        g.save()
        g.translate(guy.x.toFloat(), 0f)
        g.scale(d.toFloat(), 1f)

        if (fall > 0f) {
            val z = 1f - (1f - fall).pow(1.62f)
            g.translate(26f * z, -72f * z - 21f * sin(z * PI).toFloat())
            g.rotate((-z * 1.72f) * radToDeg)
            g.scale(1f - 0.23f * z, 1f - 0.24f * z)
        }

        if (atk != null && power > 0.1f) {
            val hx = if (heavy) ptRearHand[0] else ptLeadHand[0]
            val hy = if (heavy) ptRearHand[1] else ptLeadHand[1]
            if (mode == IronPose.BURST) {
                light(g, hx, hy, 58f * power, n)
                for (i in 0..2) {
                    val startA = clockTick * 0.16f + i * 2f
                    ring(g, hx, hy, (36f + i * 8f) * power, if (i == 0) colWhite else m.lit, 1.8f, startA, startA + 2f)
                }
            }
            if (throwing > 0.48f) {
                currentAlphaFactor = throwing
                g.save()
                g.translate(hx, hy)
                for (j in -1..1) {
                    val col = if (j == 0) (0xBC000000.toInt() or (colWhite and 0x00FFFFFF)) else (0xCC000000.toInt() or (m.lit and 0x00FFFFFF))
                    p(g, col, -9f, j * 26f - 6f, -139f - 17f * j, j * 35f - 4f, -26f, j * 26f + 2f)
                }
                g.restore()
                currentAlphaFactor = 1f
            }
        }

        ptHip[0] = hipShift + 19f
        ptHip[1] = lowerY
        drawLeg(g, n, ptHip, ptRightFoot, far = true, bend = 6f)
        drawArm(g, n, d, ptFrontShoulder, ptLeadHand, far = true, rotRad = -0.11f + poke * 0.14f, charged = mode == IronPose.BURST && power > 0.5f)

        // Pelvis
        g.save()
        g.translate(hipShift, lowerY)
        a(g, colJet, -28f, -14f, -18f, -27f, 20f, -27f, 34f, -13f, 36f, 4f, 19f, 21f, -15f, 19f, -33f, 7f)
        p(g, colSteel, -24f, -16f, 17f, -21f, 23f, -12f, 18f, 7f, -14f, 13f)
        a(g, m.lo, -29f, -8f, -2f, -14f, 24f, -9f, 30f, 3f, 13f, 17f, -20f, 13f)
        p(g, m.base, -22f, -6f, 2f, -11f, 19f, -7f, 10f, 6f, -23f, 3f)
        joint(g, 12f, 3f, 9f)
        g.restore()

        ptHip[0] = hipShift - 18f
        ptHip[1] = lowerY + 2f
        drawLeg(g, n, ptHip, ptLeftFoot, far = false, bend = -2f)

        g.save()
        g.translate(torsoX, torsoY)
        g.rotate(torsoR * radToDeg)
        drawBody(g, n, d, drive, guarding)
        g.restore()

        drawArm(g, n, d, ptBackShoulder, ptRearHand, far = false, rotRad = -0.04f - 0.20f * drive + 0.12f * prep, charged = mode == IronPose.BURST && power > 0.5f)

        if (guarding > 0f) {
            ring(g, 7f, -179f, 94f, if (guy.parry > 0) 0xFFFFF8BC.toInt() else 0xFFBCE6E9.toInt(), if (guy.parry > 0) 5f else 2f, -0.84f, 0.43f)
            ring(g, 7f, -179f, 99f, 0x99FFFAD5.toInt(), 1f, -0.78f, 0.33f)
        }
        if (guy.flash > 1) {
            light(g, 16f, -198f, guy.flash * 10f, -1)
        }
        g.restore()
    }
}
