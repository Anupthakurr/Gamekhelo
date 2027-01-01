package com.duelarena.app.ember

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.opengl.GLES30
import android.opengl.GLUtils
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Procedural mipmapped PBR texture bundle for Ember Pass.
 * Provenance: 100% original Kotlin deterministic synthesis (no external licensed textures).
 * - Color/albedo textures contain sRGB base reflectance without baked specular highlights.
 * - Normal + roughness maps store linear spatial derivatives and linear PBR roughness [0.76..0.90].
 */
class EmberPbrTextureSet(
    val asphaltAlbedoTexId: Int,
    val asphaltDetailTexId: Int,
    val foliageStoneAtlasTexId: Int,
    val horizonTexId: Int,
    val horizonAspect: Float,
) {
    fun release() {
        val ids = intArrayOf(asphaltAlbedoTexId, asphaltDetailTexId, foliageStoneAtlasTexId, horizonTexId)
            .filter { it != 0 }
            .toIntArray()
        if (ids.isNotEmpty()) GLES30.glDeleteTextures(ids.size, ids, 0)
    }
}

object EmberPbrTextures {
    fun buildAll(horizonBitmap: Bitmap?): EmberPbrTextureSet {
        val asphalt = createTileableAsphaltPair(size = 512)
        val atlas = createFoliageStoneSignAtlas(cell = 512)
        val (skyId, aspect) = uploadHorizonWithMipmaps(horizonBitmap)
        return EmberPbrTextureSet(
            asphaltAlbedoTexId = asphalt.first,
            asphaltDetailTexId = asphalt.second,
            foliageStoneAtlasTexId = atlas,
            horizonTexId = skyId,
            horizonAspect = aspect,
        )
    }

    private fun hash2(x: Int, y: Int, seed: Int): Float {
        var h = (x * 374761393) xor (y * 668265263) xor (seed * 1442695041)
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0x7FFFFFFF).toFloat() / 2147483647f)
    }

    private fun tileNoise(u: Float, v: Float, period: Int, seed: Int): Float {
        val fx = u * period
        val fy = v * period
        val x0 = floor(fx).toInt().mod(period)
        val y0 = floor(fy).toInt().mod(period)
        val x1 = (x0 + 1) % period
        val y1 = (y0 + 1) % period
        val tx = fx - floor(fx)
        val ty = fy - floor(fy)
        val sx = tx * tx * (3f - 2f * tx)
        val sy = ty * ty * (3f - 2f * ty)
        val n00 = hash2(x0, y0, seed)
        val n10 = hash2(x1, y0, seed)
        val n01 = hash2(x0, y1, seed)
        val n11 = hash2(x1, y1, seed)
        val nx0 = n00 + (n10 - n00) * sx
        val nx1 = n01 + (n11 - n01) * sx
        return nx0 + (nx1 - nx0) * sy
    }

    /**
     * Generates a seamlessly tiling 512x512 matte mineral asphalt albedo (sRGB) and
     * linear RGBA detail map (RG = tangent normal, B = linear roughness 0.76..0.90, A = macro patch mask).
     */
    private fun createTileableAsphaltPair(size: Int): Pair<Int, Int> {
        val heights = FloatArray(size * size)
        val albedoBytes = ByteArray(size * size * 4)
        val detailBytes = ByteArray(size * size * 4)

        for (y in 0 until size) {
            val v = y.toFloat() / size
            for (x in 0 until size) {
                val u = x.toFloat() / size
                val macro = tileNoise(u, v, 8, 11)
                val med = tileNoise(u, v, 24, 37)
                val fine = tileNoise(u, v, 96, 73)
                val speckle = hash2(x, y, 131)

                // Crisp mineral aggregate grain with dark bitumen binder pockets
                val chip = if (speckle > 0.87f) 0.22f else if (speckle < 0.14f) -0.18f else 0f
                val crackNoise = kotlin.math.abs(tileNoise(u, v, 12, 211) - 0.5f)
                val tarCrack = if (crackNoise < 0.018f) (1f - crackNoise / 0.018f) else 0f

                val h = (0.48f + (macro - 0.5f) * 0.20f + (med - 0.5f) * 0.22f + (fine - 0.5f) * 0.34f + chip * 0.25f - tarCrack * 0.18f)
                    .coerceIn(0f, 1f)
                heights[y * size + x] = h

                // Neutral weathered sRGB asphalt grey (#2D3036..#474B53), never mirror black or orange washed
                val pebbleBoost = if (speckle > 0.90f) 18 else if (speckle < 0.08f) -10 else 0
                val baseVal = (46f + macro * 13f + med * 10f + (fine - 0.5f) * 14f + pebbleBoost - tarCrack * 16f)
                    .coerceIn(22f, 92f)
                val warmMineral = if (speckle > 0.93f) 3f else 0f
                val p = (y * size + x) * 4
                albedoBytes[p] = (baseVal + warmMineral).toInt().coerceIn(0, 255).toByte()
                albedoBytes[p + 1] = (baseVal + 1f).toInt().coerceIn(0, 255).toByte()
                albedoBytes[p + 2] = (baseVal + 5f).toInt().coerceIn(0, 255).toByte()
                albedoBytes[p + 3] = 255.toByte()
            }
        }

        // Compute wrapped finite-difference linear normals + linear roughness [0.76..0.90]
        for (y in 0 until size) {
            val yM = (y - 1 + size) % size
            val yP = (y + 1) % size
            for (x in 0 until size) {
                val xM = (x - 1 + size) % size
                val xP = (x + 1) % size
                val hL = heights[y * size + xM]
                val hR = heights[y * size + xP]
                val hD = heights[yM * size + x]
                val hU = heights[yP * size + x]
                val nx = (hL - hR) * 1.95f
                val ny = (hD - hU) * 1.95f
                val nz = 1.0f
                val invLen = 1f / sqrt(nx * nx + ny * ny + nz * nz)

                val p = (y * size + x) * 4
                detailBytes[p] = (((nx * invLen) * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255).toByte()
                detailBytes[p + 1] = (((ny * invLen) * 0.5f + 0.5f) * 255f).toInt().coerceIn(0, 255).toByte()
                val microH = heights[y * size + x]
                // Linear matte asphalt roughness 0.76..0.90; compressed tar tracks slightly lower (~0.68)
                val roughLin = (0.76f + microH * 0.13f).coerceIn(0.66f, 0.90f)
                detailBytes[p + 2] = (roughLin * 255f).toInt().coerceIn(0, 255).toByte()
                // Macro repair/moisture modulation channel
                val u = x.toFloat() / size
                val v = y.toFloat() / size
                val macroVar = tileNoise(u, v, 6, 307)
                detailBytes[p + 3] = (macroVar * 255f).toInt().coerceIn(0, 255).toByte()
            }
        }

        val albedoTex = uploadRawRgbaMipmapped(size, size, albedoBytes, repeat = true)
        val detailTex = uploadRawRgbaMipmapped(size, size, detailBytes, repeat = true)
        return albedoTex to detailTex
    }

    /**
     * 1024x1024 mipmapped botanical & masonry atlas (2x2 quadrants of 512px):
     * - (0,0): Detailed cedar evergreen branch cluster (organic needles + bark boughs)
     * - (1,0): Sparse golden yellow maple foliage spray (irregular leaf lobes + sky openings)
     * - (0,1): Weathered ashlar stone retaining wall + mossy mortar joints + edge lichen
     * - (1,1): High-contrast roadside Left-Turn / Right-Turn chevron sign face
     */
    private fun createFoliageStoneSignAtlas(cell: Int): Int {
        val total = cell * 2
        val bmp = Bitmap.createBitmap(total, total, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // (0,0) Botanical Cedar Evergreen Crown Card (overlapping bough sprays with deep inner shadow)
        drawCedarCrownCard(c, p, 0f, 0f, cell.toFloat())

        // (1,0) Yellow Autumn Maple Canopy Card (irregular organic branch clusters with sky breaks)
        drawYellowMapleCard(c, p, cell.toFloat(), 0f, cell.toFloat())

        // (0,1) Weathered Stone Retaining Wall Masonry with Damp Mortar & Moss
        drawStoneWallTile(c, p, 0f, cell.toFloat(), cell.toFloat())

        // (1,1) Left-Turn / Right-Turn Galvanized Steel & Reflective Chevron Plaque
        drawChevronSignTile(c, p, cell.toFloat(), cell.toFloat(), cell.toFloat())

        val id = uploadBitmapMipmapped(bmp, repeat = false)
        bmp.recycle()
        return id
    }

    private fun drawCedarCrownCard(c: Canvas, p: Paint, ox: Float, oy: Float, size: Float) {
        val cx = ox + size * 0.5f
        // Central dark tapered cedar bark trunk with irregular stubs
        p.style = Paint.Style.FILL
        p.color = Color.rgb(44, 34, 27)
        val trunk = Path().apply {
            moveTo(cx - size * 0.018f, oy + size * 0.08f)
            lineTo(cx + size * 0.018f, oy + size * 0.08f)
            lineTo(cx + size * 0.052f, oy + size)
            lineTo(cx - size * 0.052f, oy + size)
            close()
        }
        c.drawPath(trunk, p)

        // Solid shadowed core cedar bough silhouettes so needles read dense against sky without flat line artifacts
        p.style = Paint.Style.FILL
        for (tier in 0..8) {
            val baseY = oy + size * (0.12f + tier * 0.088f)
            val halfSpan = size * (0.09f + tier * 0.042f).coerceAtMost(0.42f)
            p.color = Color.rgb(16 + (tier % 2) * 5, 29 + (tier % 2) * 6, 20 + (tier % 2) * 4)
            val path = Path().apply {
                moveTo(cx, baseY - size * 0.05f)
                lineTo(cx + halfSpan, baseY + size * 0.12f)
                lineTo(cx + halfSpan * 0.4f, baseY + size * 0.15f)
                lineTo(cx - halfSpan * 0.4f, baseY + size * 0.15f)
                lineTo(cx - halfSpan, baseY + size * 0.12f)
                close()
            }
            c.drawPath(path, p)
        }

        // Outer organic tufted conifer boughs in darker rich evergreen shades
        val cedarDark = intArrayOf(
            Color.rgb(20, 38, 25),
            Color.rgb(28, 50, 32),
            Color.rgb(36, 62, 39),
            Color.rgb(46, 76, 44),
        )
        for (tier in 0..9) {
            val baseY = oy + size * (0.10f + tier * 0.085f)
            val span = size * (0.12f + tier * 0.038f).coerceAtMost(0.45f)
            val boughCount = 14 + tier * 4
            for (b in 0 until boughCount) {
                val hA = hash2(tier * 31 + b, tier * 17, 19)
                val hB = hash2(b * 41, tier * 53, 89)
                val frac = (hA - 0.5f) * 2f
                val bx = cx + frac * span
                val droop = kotlin.math.abs(frac) * size * 0.055f + hB * size * 0.025f
                val by = baseY + droop
                p.color = cedarDark[(tier + b) % cedarDark.size]
                p.strokeWidth = 2.8f + hB * 2.6f
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                for (n in 0..5) {
                    val ang = (-1.1 + n * 0.40 + (hA - 0.5f) * 0.5) + if (frac < 0) 0.4 else -0.4
                    val len = size * (0.038f + hash2(n, b + tier * 13, 5) * 0.044f)
                    val ex = bx + (cos(ang) * len).toFloat()
                    val ey = by + (sin(ang) * len).toFloat()
                    c.drawLine(bx, by, ex, ey, p)
                }
            }
        }
        p.style = Paint.Style.FILL
    }

    private fun drawYellowMapleCard(c: Canvas, p: Paint, ox: Float, oy: Float, size: Float) {
        val cx = ox + size * 0.5f
        // Forking dark hardwood limbs
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.color = Color.rgb(52, 41, 33)
        p.strokeWidth = size * 0.042f
        c.drawLine(cx, oy + size, cx + size * 0.02f, oy + size * 0.45f, p)
        p.strokeWidth = size * 0.022f
        c.drawLine(cx, oy + size * 0.62f, cx - size * 0.24f, oy + size * 0.36f, p)
        c.drawLine(cx, oy + size * 0.54f, cx + size * 0.25f, oy + size * 0.34f, p)
        c.drawLine(cx, oy + size * 0.46f, cx - size * 0.14f, oy + size * 0.20f, p)
        c.drawLine(cx, oy + size * 0.46f, cx + size * 0.16f, oy + size * 0.18f, p)

        // Organic scalloped autumn yellow/ochre leaf sprays with natural air pockets
        p.style = Paint.Style.FILL
        val mapleCols = intArrayOf(
            Color.rgb(122, 82, 22),
            Color.rgb(158, 108, 24),
            Color.rgb(196, 144, 30),
            Color.rgb(218, 174, 52),
            Color.rgb(184, 106, 26),
        )
        for (i in 0 until 210) {
            val h1 = hash2(i, 7, 401)
            val h2 = hash2(i, 19, 509)
            val h3 = hash2(i, 31, 617)
            val ang = h1 * 2f * PI.toFloat()
            val rad = sqrt(h2) * size * 0.40f
            val lx = cx + cos(ang) * rad * 0.96f
            val ly = oy + size * 0.38f + sin(ang) * rad * 0.72f
            if (ly < oy + size * 0.05f || ly > oy + size * 0.76f) continue
            // Leave tiny airy gaps on the perimeter for authentic canopy silhouette
            if (rad > size * 0.28f && h3 > 0.76f) continue
            p.color = mapleCols[(i + (h3 * 5).toInt()) % mapleCols.size]
            val lw = size * (0.016f + h3 * 0.022f)
            c.save()
            c.translate(lx, ly)
            c.rotate((h1 * 360f))
            c.drawOval(-lw, -lw * 0.58f, lw, lw * 0.58f, p)
            c.restore()
        }
    }

    private fun drawStoneWallTile(c: Canvas, p: Paint, ox: Float, oy: Float, size: Float) {
        // Dark mortar recess background
        p.style = Paint.Style.FILL
        p.color = Color.rgb(42, 44, 41)
        c.drawRect(ox, oy, ox + size, oy + size, p)

        // Weathered mountain granite courses with horizontal joints & subtle ledge moss
        val rows = 5
        val rowH = size / rows
        for (r in 0 until rows) {
            val y0 = oy + r * rowH
            var xCursor = if (r % 2 == 1) -size * 0.16f else 0f
            var colIdx = 0
            while (xCursor < size) {
                val h = hash2(colIdx, r, 733)
                val bw = size * (0.28f + h * 0.16f)
                val bx0 = max(ox, ox + xCursor + 3.5f)
                val bx1 = min(ox + size, ox + xCursor + bw - 3.5f)
                val by0 = y0 + 3.5f
                val by1 = y0 + rowH - 3.5f
                if (bx1 > bx0 + 4f) {
                    val base = (118 + (h * 34f).toInt() - r * 5).coerceIn(88, 156)
                    val warm = (hash2(colIdx + 11, r * 3, 91) * 12f).toInt()
                    p.color = Color.rgb(base + warm, base + warm / 2, base - 5)
                    c.drawRect(bx0, by0, bx1, by1, p)

                    // Subtle stone grain texture streaks + moss only hugging top/bottom mortar joints
                    if (r == 0 || h > 0.52f) {
                        p.color = Color.argb(135, 58, 76, 44)
                        c.drawRect(bx0, by0, bx1, by0 + rowH * 0.16f, p)
                    }
                    if (r == rows - 1 || h < 0.35f) {
                        p.color = Color.argb(115, 48, 66, 38)
                        c.drawRect(bx0, by1 - rowH * 0.14f, bx1, by1, p)
                    }
                }
                xCursor += bw
                colIdx++
            }
        }
    }

    private fun drawChevronSignTile(c: Canvas, p: Paint, ox: Float, oy: Float, size: Float) {
        p.style = Paint.Style.FILL
        // Slightly weathered dark galvanized steel border + matte high-vis amber road sign
        p.color = Color.rgb(32, 36, 42)
        c.drawRect(ox, oy, ox + size, oy + size, p)
        val pad = size * 0.06f
        p.color = Color.rgb(232, 174, 42)
        c.drawRect(ox + pad, oy + pad, ox + size - pad, oy + size - pad, p)

        // Crisp left-turn chevron arrow in ink charcoal
        p.color = Color.rgb(22, 26, 32)
        val cx = ox + size * 0.5f
        val cy = oy + size * 0.5f
        val w = size * 0.24f
        val h = size * 0.28f
        val path = Path().apply {
            moveTo(cx + w * 0.72f, cy - h)
            lineTo(cx + w * 0.14f, cy - h)
            lineTo(cx - w * 0.78f, cy)
            lineTo(cx + w * 0.14f, cy + h)
            lineTo(cx + w * 0.72f, cy + h)
            lineTo(cx - w * 0.18f, cy)
            close()
        }
        c.drawPath(path, p)
    }

    private fun uploadHorizonWithMipmaps(bmp: Bitmap?): Pair<Int, Float> {
        val safeBmp = bmp ?: Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(168, 176, 190))
        }
        val aspect = safeBmp.width.toFloat() / max(1, safeBmp.height).toFloat()
        val id = uploadBitmapMipmapped(safeBmp, repeat = false)
        if (bmp == null) safeBmp.recycle()
        return id to aspect
    }

    private fun uploadRawRgbaMipmapped(width: Int, height: Int, rgba: ByteArray, repeat: Boolean): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
        val buf = ByteBuffer.allocateDirect(rgba.size).apply {
            put(rgba)
            position(0)
        }
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, width, height, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return id
    }

    private fun uploadBitmapMipmapped(bmp: Bitmap, repeat: Boolean): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, wrap)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, wrap)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bmp, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return id
    }
}
