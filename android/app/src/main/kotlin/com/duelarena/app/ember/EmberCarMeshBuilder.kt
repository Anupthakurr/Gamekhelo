package com.duelarena.app.ember

import com.duelarena.core.EmberBodyKit
import com.duelarena.core.EmberBodyShape
import com.duelarena.core.EmberDecalStyle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Unified 56-byte (14 float) PBR vertex buffer builder used by both vehicles and 3D scenery:
 *   0..2:  pos (x, y, z)
 *   3..5:  norm (nx, ny, nz)
 *   6..9:  sRGB color (r, g, b, a) — pure albedo without baked specular highlights
 *   10..11: uv (u, v)
 *   12:    matId (0=clearcoat paint, 1=glass, 2=brushed metal, 3=rubber/matte, 4=emissive, 5=asphalt, 6=water, 7=atlas)
 *   13:    roughness (linear PBR roughness 0.04..0.90)
 */
class PbrMeshBuilder(
    initialFloats: Int = 8192,
    private val negateZ: Boolean = false,
) {
    private var buf = FloatArray(initialFloats)
    private var count = 0
    val vertexCount: Int get() = count / 14

    fun clear() {
        count = 0
    }

    fun fillDirectBuffer(dst: FloatBuffer): Int {
        val usable = min(count, dst.capacity())
        if (usable <= 0) return 0
        dst.clear()
        dst.put(buf, 0, usable)
        dst.flip()
        return usable
    }

    fun tri(
        a: FloatArray,
        b: FloatArray,
        c: FloatArray,
        rgba: Int,
        matId: Float,
        roughness: Float,
        uvA: FloatArray = ZERO_UV,
        uvB: FloatArray = ZERO_UV,
        uvC: FloatArray = ZERO_UV,
        normA: FloatArray? = null,
        normB: FloatArray? = null,
        normC: FloatArray? = null,
    ) {
        val az = if (negateZ) -a[2] else a[2]
        val bz = if (negateZ) -b[2] else b[2]
        val cz = if (negateZ) -c[2] else c[2]
        val fnx: Float
        val fny: Float
        val fnz: Float
        if (normA == null || normB == null || normC == null) {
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
            fnx = nx; fny = ny; fnz = nz
        } else {
            fnx = 0f; fny = 1f; fnz = 0f
        }
        val cr = ((rgba ushr 16) and 0xFF) / 255f
        val cg = ((rgba ushr 8) and 0xFF) / 255f
        val cb = (rgba and 0xFF) / 255f
        val ca = ((rgba ushr 24) and 0xFF) / 255f

        val na = normA ?: floatArrayOf(fnx, fny, fnz)
        val nb = normB ?: floatArrayOf(fnx, fny, fnz)
        val nc = normC ?: floatArrayOf(fnx, fny, fnz)

        push(a[0], a[1], az, na[0], na[1], na[2], cr, cg, cb, ca, uvA[0], uvA[1], matId, roughness)
        push(b[0], b[1], bz, nb[0], nb[1], nb[2], cr, cg, cb, ca, uvB[0], uvB[1], matId, roughness)
        push(c[0], c[1], cz, nc[0], nc[1], nc[2], cr, cg, cb, ca, uvC[0], uvC[1], matId, roughness)
    }

    fun quad(
        a: FloatArray,
        b: FloatArray,
        c: FloatArray,
        d: FloatArray,
        rgba: Int,
        matId: Float,
        roughness: Float,
        uvA: FloatArray = ZERO_UV,
        uvB: FloatArray = ZERO_UV,
        uvC: FloatArray = ZERO_UV,
        uvD: FloatArray = ZERO_UV,
    ) {
        tri(a, b, c, rgba, matId, roughness, uvA, uvB, uvC)
        tri(a, c, d, rgba, matId, roughness, uvA, uvC, uvD)
    }

    fun addBox(
        x0: Float, x1: Float, y0: Float, y1: Float, z0: Float, z1: Float,
        rgba: Int, matId: Float, roughness: Float,
    ) {
        quad(floatArrayOf(x0, y0, z1), floatArrayOf(x1, y0, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x0, y1, z1), rgba, matId, roughness)
        quad(floatArrayOf(x1, y0, z0), floatArrayOf(x0, y0, z0), floatArrayOf(x0, y1, z0), floatArrayOf(x1, y1, z0), rgba, matId, roughness)
        quad(floatArrayOf(x0, y0, z0), floatArrayOf(x0, y0, z1), floatArrayOf(x0, y1, z1), floatArrayOf(x0, y1, z0), rgba, matId, roughness)
        quad(floatArrayOf(x1, y0, z1), floatArrayOf(x1, y0, z0), floatArrayOf(x1, y1, z0), floatArrayOf(x1, y1, z1), rgba, matId, roughness)
        quad(floatArrayOf(x0, y1, z1), floatArrayOf(x1, y1, z1), floatArrayOf(x1, y1, z0), floatArrayOf(x0, y1, z0), rgba, matId, roughness)
    }

    fun toFloatBuffer(): FloatBuffer =
        ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(buf, 0, count)
            position(0)
        }

    private fun push(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float, a: Float,
        u: Float, v: Float, matId: Float, roughness: Float,
    ) {
        if (count + 14 > buf.size) {
            buf = buf.copyOf(buf.size * 2)
        }
        buf[count++] = x; buf[count++] = y; buf[count++] = z
        buf[count++] = nx; buf[count++] = ny; buf[count++] = nz
        buf[count++] = r; buf[count++] = g; buf[count++] = b; buf[count++] = a
        buf[count++] = u; buf[count++] = v; buf[count++] = matId; buf[count++] = roughness
    }

    companion object {
        val ZERO_UV = floatArrayOf(0f, 0f)
        const val MAT_PAINT = 0.0f
        const val MAT_GLASS = 1.0f
        const val MAT_METAL = 2.0f
        const val MAT_MATTE = 3.0f
        const val MAT_EMISSIVE = 4.0f
        const val MAT_ASPHALT = 5.0f
        const val MAT_WATER = 6.0f
        const val MAT_ATLAS = 7.0f
    }
}

/**
 * Smooth-normal welding collector for curved sculptural car panels (rear haunches, wheel arches,
 * roof crown, bonnet) so environment reflections roll smoothly across surfaces without polygon facets.
 */
private class SmoothGroupCollector(private val matId: Float, private val roughness: Float) {
    private data class VertexKey(val gx: Int, val gy: Int, val gz: Int, val col: Int)
    private data class AccVert(
        val x: Float, val y: Float, val z: Float,
        val rgba: Int,
        var nx: Float = 0f, var ny: Float = 0f, var nz: Float = 0f,
    )
    private val map = HashMap<VertexKey, Int>()
    private val verts = ArrayList<AccVert>(512)
    private val tris = ArrayList<Triple<Int, Int, Int>>(512)

    private fun indexFor(p: FloatArray, rgba: Int): Int {
        // Flip z into OpenGL convention immediately so accumulated normals match GL winding
        val gz = -p[2]
        val key = VertexKey(
            (p[0] * 250f).roundToInt(),
            (p[1] * 250f).roundToInt(),
            (gz * 250f).roundToInt(),
            rgba,
        )
        return map.getOrPut(key) {
            verts.add(AccVert(p[0], p[1], gz, rgba))
            verts.lastIndex
        }
    }

    fun addTri(a: FloatArray, b: FloatArray, c: FloatArray, rgba: Int) {
        val ia = indexFor(a, rgba)
        val ib = indexFor(b, rgba)
        val ic = indexFor(c, rgba)
        val va = verts[ia]; val vb = verts[ib]; val vc = verts[ic]
        val ux = vb.x - va.x; val uy = vb.y - va.y; val uz = vb.z - va.z
        val vx = vc.x - va.x; val vy = vc.y - va.y; val vz = vc.z - va.z
        val nx = uy * vz - uz * vy
        val ny = uz * vx - ux * vz
        val nz = ux * vy - uy * vx
        va.nx += nx; va.ny += ny; va.nz += nz
        vb.nx += nx; vb.ny += ny; vb.nz += nz
        vc.nx += nx; vc.ny += ny; vc.nz += nz
        tris.add(Triple(ia, ib, ic))
    }

    fun addQuad(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, rgba: Int) {
        addTri(a, b, c, rgba)
        addTri(a, c, d, rgba)
    }

    fun flushInto(dst: PbrMeshBuilder) {
        for (v in verts) {
            val l = sqrt(v.nx * v.nx + v.ny * v.ny + v.nz * v.nz)
            if (l > 1e-5f) {
                v.nx /= l; v.ny /= l; v.nz /= l
            } else {
                v.nx = 0f; v.ny = 1f; v.nz = 0f
            }
        }
        for ((ia, ib, ic) in tris) {
            val a = verts[ia]; val b = verts[ib]; val c = verts[ic]
            // Already negated Z inside AccVert; emit directly into temporary non-negateZ path
            dst.tri(
                floatArrayOf(a.x, a.y, -a.z),
                floatArrayOf(b.x, b.y, -b.z),
                floatArrayOf(c.x, c.y, -c.z),
                a.rgba,
                matId,
                roughness,
                normA = floatArrayOf(a.nx, a.ny, a.nz),
                normB = floatArrayOf(b.nx, b.ny, b.nz),
                normC = floatArrayOf(c.nx, c.ny, c.nz),
            )
        }
    }
}

data class EmberPbrCarMeshes(
    val bodyOpaque: PbrMeshBuilder,
    val glassLayer: PbrMeshBuilder,
)

/**
 * Generates multi-material, smooth-normal, bevelled PBR car geometry (clearcoat 0.14–0.20,
 * brushed metal 0.34–0.44, dark automotive rubber/carbon 0.76–0.88, tinted glass over cabin depth).
 * Provenance: 100% original procedural GT geometry built in code for DuelArena.
 */
object EmberCarMeshBuilder {
    const val RUBY_PAINT_BASE = 0xFFA20E14.toInt() // Pure ruby base sRGB (no baked highlights)
    const val ROSSO_PAINT_BASE = 0xFFB01218.toInt()

    fun buildCarBody(
        specId: String,
        skin: IntArray,
        shape: EmberBodyShape,
        isGhost: Boolean,
        kit: EmberBodyKit = EmberBodyKit.STOCK,
        decal: EmberDecalStyle = EmberDecalStyle.NONE,
        isPolice: Boolean = false,
        defaultPaintIdx: Int = 0,
    ): EmberPbrCarMeshes {
        // Use clean single sRGB base coat without fake baked highlights (lighting & reflections create sheen)
        val pureCoat = when {
            isGhost -> skin[0]
            isPolice -> 0xFF1A1E26.toInt()
            specId == "gt_ember" && defaultPaintIdx == 0 -> RUBY_PAINT_BASE
            specId == "ferrari_corsa" && defaultPaintIdx == 0 -> ROSSO_PAINT_BASE
            else -> skin[0]
        }
        val trimCarbon = if (isGhost) skin[3] else 0xFF14161A.toInt()
        val wheelWellBlack = if (isGhost) skin[3] else 0xFF0A0B0E.toInt()
        val brushedMetal = if (isGhost) skin[4] else 0xFF8C929C.toInt()
        val exhaustBore = 0xFF09090B.toInt()
        val creamPlate = if (isGhost) skin[4] else 0xFFEAE3D2.toInt()
        val accentEdge = skin[4]

        val body = PbrMeshBuilder(initialFloats = 16384, negateZ = true)
        val glass = PbrMeshBuilder(initialFloats = 2048, negateZ = true)
        val wide = if (kit == EmberBodyKit.WIDEBODY) 0.09f else 0f

        if (shape == EmberBodyShape.BOXY_4X4_SUV) {
            buildSuvBody(body, glass, pureCoat, trimCarbon, wheelWellBlack, brushedMetal, exhaustBore, creamPlate, accentEdge, wide, isGhost, decal, isPolice)
            return EmberPbrCarMeshes(body, glass)
        }

        val roofH = when (shape) {
            EmberBodyShape.LOW_SUPERCAR -> 1.17f
            EmberBodyShape.HYPER_WEDGE -> 1.15f
            EmberBodyShape.MUSCLE_GT -> 1.30f
            else -> 1.26f
        }
        val wingH = when {
            kit == EmberBodyKit.GT_AERO -> 1.18f
            shape == EmberBodyShape.HYPER_WEDGE -> 1.14f
            shape == EmberBodyShape.LOW_SUPERCAR -> 1.09f
            shape == EmberBodyShape.MUSCLE_GT -> 1.04f
            else -> 1.095f
        }

        val paintSmooth = SmoothGroupCollector(PbrMeshBuilder.MAT_PAINT, roughness = 0.16f)

        fun symPaint(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, col: Int = pureCoat) {
            paintSmooth.addQuad(a, b, c, d, col)
            paintSmooth.addQuad(
                floatArrayOf(-b[0], b[1], b[2]),
                floatArrayOf(-a[0], a[1], a[2]),
                floatArrayOf(-d[0], d[1], d[2]),
                floatArrayOf(-c[0], c[1], c[2]),
                col,
            )
        }

        // 1. Interior Cabin Depth Cavity (matte dark bolsters, headrests, rear deck inside glasshouse)
        if (!isGhost) {
            val cabinDark = 0xFF0E1014.toInt()
            val seatCharcoal = 0xFF1A1D24.toInt()
            body.addBox(-0.62f, 0.62f, 0.56f, 0.72f, -1.25f, 0.78f, cabinDark, PbrMeshBuilder.MAT_MATTE, 0.88f)
            // Rear parcel shelf + left/right bucket seat backs + sport headrests behind rear window
            body.quad(floatArrayOf(-0.66f, 0.80f, -1.52f), floatArrayOf(0.66f, 0.80f, -1.52f), floatArrayOf(0.66f, 0.82f, -0.78f), floatArrayOf(-0.66f, 0.82f, -0.78f), cabinDark, PbrMeshBuilder.MAT_MATTE, 0.88f)
            for (sx in floatArrayOf(-0.32f, 0.32f)) {
                body.addBox(sx - 0.17f, sx + 0.17f, 0.66f, 1.03f, -0.45f, -0.26f, seatCharcoal, PbrMeshBuilder.MAT_MATTE, 0.84f)
                body.addBox(sx - 0.11f, sx + 0.11f, 1.03f, 1.15f, -0.41f, -0.28f, seatCharcoal, PbrMeshBuilder.MAT_MATTE, 0.84f)
            }
        }

        // 2. Dark Matte Wheel Wells / Inner Arch Tubs tucked cleanly INSIDE front & rear fenders
        val wellDepth = 0.34f
        for (axZ in floatArrayOf(1.39f, -1.42f)) {
            val wheelRadiusCut = if (axZ > 0f) 0.395f else 0.425f
            for (sideSign in floatArrayOf(-1f, 1f)) {
                val outerX = sideSign * ((if (axZ > 0f) 0.965f else 1.025f) + wide)
                val innerX = outerX - sideSign * wellDepth
                val segs = 12
                for (i in 0 until segs) {
                    val a0 = (PI * i / segs).toFloat()
                    val a1 = (PI * (i + 1) / segs).toFloat()
                    val y0 = 0.365f + sin(a0) * wheelRadiusCut
                    val z0 = axZ + cos(a0) * wheelRadiusCut
                    val y1 = 0.365f + sin(a1) * wheelRadiusCut
                    val z1 = axZ + cos(a1) * wheelRadiusCut
                    body.quad(
                        floatArrayOf(outerX, y0, z0),
                        floatArrayOf(innerX, y0, z0),
                        floatArrayOf(innerX, y1, z1),
                        floatArrayOf(outerX, y1, z1),
                        wheelWellBlack, PbrMeshBuilder.MAT_MATTE, 0.88f,
                    )
                    // Back-plate closing wheel tub inward
                    body.tri(
                        floatArrayOf(innerX, 0.365f, axZ),
                        floatArrayOf(innerX, y0, z0),
                        floatArrayOf(innerX, y1, z1),
                        wheelWellBlack, PbrMeshBuilder.MAT_MATTE, 0.90f,
                    )
                }
            }
        }

        // 3. Sculpted Curved Coupe Bodywork with Muscular Rear Quarter Haunches, Seamless Wheel-Arch Cutouts & Bevelled Creases
        // Each station defines sillY, mY (flare crest / arch brow), beltY, and crownY explicitly so adjacent quads share vertices 100% seamlessly!
        val zStations = floatArrayOf(-2.14f, -1.94f, -1.80f, -1.42f, -1.04f, -0.86f, 0.25f, 1.00f, 1.39f, 1.78f, 2.08f)
        val xWidth = floatArrayOf(0.99f + wide, 1.03f + wide, 1.05f + wide, 1.06f + wide, 1.05f + wide, 1.02f + wide, 0.99f + wide, 1.00f + wide, 1.01f + wide, 0.98f + wide, 0.91f + wide)
        val shoulderWidth = floatArrayOf(0.93f + wide, 0.97f + wide, 0.98f + wide, 0.99f + wide, 0.98f + wide, 0.94f + wide, 0.91f + wide, 0.91f + wide, 0.92f + wide, 0.89f + wide, 0.84f + wide)
        val sillY = floatArrayOf(0.24f, 0.21f, 0.20f, 0.20f, 0.19f, 0.18f, 0.18f, 0.19f, 0.20f, 0.20f, 0.21f)
        val midY = floatArrayOf(0.56f, 0.62f, 0.66f, 0.78f, 0.66f, 0.62f, 0.58f, 0.62f, 0.75f, 0.62f, 0.44f)
        val beltY = floatArrayOf(0.84f, 0.89f, 0.91f, 0.92f, 0.91f, 0.87f, 0.82f, 0.79f, 0.77f, 0.70f, 0.56f)
        val crownY = floatArrayOf(0.86f, 0.88f, 0.89f, 0.90f, 0.89f, 0.86f, 0.84f, 0.78f, 0.74f, 0.66f, 0.54f)

        for (i in 0 until zStations.lastIndex) {
            val z0 = zStations[i]
            val z1 = zStations[i + 1]
            val mX0 = max(xWidth[i], shoulderWidth[i]) + 0.024f
            val mX1 = max(xWidth[i + 1], shoulderWidth[i + 1]) + 0.024f

            val inRearArch = (i == 2 || i == 3)
            val inFrontArch = (i == 7 || i == 8)

            if (!inRearArch && !inFrontArch) {
                // Full flank wall between sillY and midY; transition verticals at arch mouths connect seamlessly!
                symPaint(
                    floatArrayOf(xWidth[i], sillY[i], z0),
                    floatArrayOf(mX0, midY[i], z0),
                    floatArrayOf(mX1, midY[i + 1], z1),
                    floatArrayOf(xWidth[i + 1], sillY[i + 1], z1),
                )
            } else {
                // Arched fender lip crest curving smoothly over rubber tyre without a single gap
                val archLow0 = if (i == 2 || i == 7) 0.52f else 0.75f
                val archLow1 = if (i == 3 || i == 8) 0.52f else 0.75f
                symPaint(
                    floatArrayOf(xWidth[i], min(midY[i] - 0.03f, archLow0), z0),
                    floatArrayOf(mX0, midY[i], z0),
                    floatArrayOf(mX1, midY[i + 1], z1),
                    floatArrayOf(xWidth[i + 1], min(midY[i + 1] - 0.03f, archLow1), z1),
                )
            }
            // Sculpted flared haunch crest + bevel shoulder catching sky/tree/guardrail reflections cleanly
            symPaint(
                floatArrayOf(mX0, midY[i], z0),
                floatArrayOf(shoulderWidth[i], beltY[i], z0),
                floatArrayOf(shoulderWidth[i + 1], beltY[i + 1], z1),
                floatArrayOf(mX1, midY[i + 1], z1),
            )
            // Upper deck/fender shoulder top bevel curving gracefully toward cabin / hood
            val innerTopX0 = if (i <= 4) 0.72f else if (i == 5) 0.73f else 0.76f
            val innerTopX1 = if (i + 1 <= 4) 0.72f else if (i + 1 == 5) 0.73f else 0.76f
            symPaint(
                floatArrayOf(shoulderWidth[i], beltY[i], z0),
                floatArrayOf(innerTopX0, crownY[i], z0),
                floatArrayOf(innerTopX1, crownY[i + 1], z1),
                floatArrayOf(shoulderWidth[i + 1], beltY[i + 1], z1),
            )
        }

        // Hood center crown (2 curved strips for smooth bonnet reflection roll) & rear trunk decklid
        paintSmooth.addQuad(floatArrayOf(-0.76f, 0.78f, 0.98f), floatArrayOf(0f, 0.80f, 0.98f), floatArrayOf(0f, 0.56f, 2.08f), floatArrayOf(-0.76f, 0.54f, 2.08f), pureCoat)
        paintSmooth.addQuad(floatArrayOf(0f, 0.80f, 0.98f), floatArrayOf(0.76f, 0.78f, 0.98f), floatArrayOf(0.76f, 0.54f, 2.08f), floatArrayOf(0f, 0.56f, 2.08f), pureCoat)
        paintSmooth.addQuad(floatArrayOf(-0.76f, 0.84f, 0.25f), floatArrayOf(0f, 0.86f, 0.25f), floatArrayOf(0f, 0.80f, 0.98f), floatArrayOf(-0.76f, 0.78f, 0.98f), pureCoat)
        paintSmooth.addQuad(floatArrayOf(0f, 0.86f, 0.25f), floatArrayOf(0.76f, 0.84f, 0.25f), floatArrayOf(0.76f, 0.78f, 0.98f), floatArrayOf(0f, 0.80f, 0.98f), pureCoat)
        paintSmooth.addQuad(floatArrayOf(-0.72f, 0.86f, -2.14f), floatArrayOf(0f, 0.88f, -2.14f), floatArrayOf(0f, 0.90f, -1.56f), floatArrayOf(-0.72f, 0.89f, -1.56f), pureCoat)
        paintSmooth.addQuad(floatArrayOf(0f, 0.88f, -2.14f), floatArrayOf(0.72f, 0.86f, -2.14f), floatArrayOf(0.72f, 0.89f, -1.56f), floatArrayOf(0f, 0.90f, -1.56f), pureCoat)

        // Cambered Roof Crown + Bevelled C-Pillars & A-Pillars + Paint Front Bumper Valance
        paintSmooth.addQuad(floatArrayOf(-0.56f, roofH - 0.01f, -0.34f), floatArrayOf(0f, roofH + 0.025f, -0.34f), floatArrayOf(0f, roofH + 0.025f, 0.56f), floatArrayOf(-0.56f, roofH - 0.01f, 0.56f), pureCoat)
        paintSmooth.addQuad(floatArrayOf(0f, roofH + 0.025f, -0.34f), floatArrayOf(0.56f, roofH - 0.01f, -0.34f), floatArrayOf(0.56f, roofH - 0.01f, 0.56f), floatArrayOf(0f, roofH + 0.025f, 0.56f), pureCoat)
        symPaint(floatArrayOf(0.56f, roofH - 0.01f, -0.34f), floatArrayOf(0.64f, roofH - 0.03f, -0.36f), floatArrayOf(0.64f, roofH - 0.03f, 0.54f), floatArrayOf(0.56f, roofH - 0.01f, 0.56f))
        // Flying buttress C-pillars framing fastback rear glass
        symPaint(floatArrayOf(0.56f, roofH - 0.02f, -0.36f), floatArrayOf(0.66f, roofH - 0.03f, -0.36f), floatArrayOf(0.92f, 0.88f, -1.62f), floatArrayOf(0.71f, 0.89f, -1.60f))
        symPaint(floatArrayOf(0.57f, roofH - 0.02f, 0.55f), floatArrayOf(0.64f, roofH - 0.03f, 0.54f), floatArrayOf(0.84f, 0.80f, 1.38f), floatArrayOf(0.75f, 0.80f, 1.38f))
        // Nose fascia + lower matte carbon front splitter
        paintSmooth.addQuad(floatArrayOf(-0.90f - wide, 0.21f, 2.11f), floatArrayOf(0.90f + wide, 0.21f, 2.11f), floatArrayOf(0.86f + wide, 0.55f, 2.08f), floatArrayOf(-0.86f - wide, 0.55f, 2.08f), pureCoat)

        // Rear Upper Deck Bevel Lip + Full-Width Lower Valance & Side Corners Stitched Flush to z = -2.14f & Diffuser
        paintSmooth.addQuad(floatArrayOf(-0.98f - wide, 0.80f, -2.14f), floatArrayOf(0.98f + wide, 0.80f, -2.14f), floatArrayOf(0.93f + wide, 0.84f, -2.14f), floatArrayOf(-0.93f - wide, 0.84f, -2.14f), pureCoat)
        paintSmooth.addQuad(floatArrayOf(-0.99f - wide, 0.19f, -2.14f), floatArrayOf(0.99f + wide, 0.19f, -2.14f), floatArrayOf(0.99f + wide, 0.50f, -2.14f), floatArrayOf(-0.99f - wide, 0.50f, -2.14f), pureCoat)
        symPaint(floatArrayOf(0.91f, 0.50f, -2.14f), floatArrayOf(0.99f + wide, 0.50f, -2.14f), floatArrayOf(0.98f + wide, 0.80f, -2.14f), floatArrayOf(0.91f, 0.80f, -2.14f))
        // Corner bevels connecting side haunch wall seamlessly into rear bumper fascia down to lower sill
        symPaint(floatArrayOf(0.99f + wide, 0.19f, -2.14f), floatArrayOf(1.03f + wide, 0.21f, -1.94f), floatArrayOf(0.97f + wide, 0.89f, -1.94f), floatArrayOf(0.93f + wide, 0.84f, -2.14f))

        // Sculpted Paint Wing Mirrors (stalk + housing)
        symPaint(floatArrayOf(0.93f + wide, 0.83f, 0.42f), floatArrayOf(1.16f + wide, 0.89f, 0.35f), floatArrayOf(1.15f + wide, 0.96f, 0.49f), floatArrayOf(0.95f + wide, 0.88f, 0.49f))

        paintSmooth.flushInto(body)

        // Optional clean racing decals without overriding curved specular reflection normals
        if (decal == EmberDecalStyle.RACING_STRIPES || decal == EmberDecalStyle.TRICOLOR) {
            val cols = if (decal == EmberDecalStyle.TRICOLOR) intArrayOf(0xFFFF9933.toInt(), 0xFFFFFFFF.toInt(), 0xFF138808.toInt()) else intArrayOf(accentEdge, accentEdge)
            cols.forEachIndexed { idx, col ->
                val sx = if (cols.size == 3) -0.18f + idx * 0.18f else if (idx == 0) -0.16f else 0.16f
                body.quad(floatArrayOf(sx - 0.06f, roofH + 0.028f, -0.32f), floatArrayOf(sx + 0.06f, roofH + 0.028f, -0.32f), floatArrayOf(sx + 0.06f, roofH + 0.028f, 0.52f), floatArrayOf(sx - 0.06f, roofH + 0.028f, 0.52f), col, PbrMeshBuilder.MAT_PAINT, 0.16f)
                body.quad(floatArrayOf(sx - 0.06f, 0.884f, -2.10f), floatArrayOf(sx + 0.06f, 0.884f, -2.10f), floatArrayOf(sx + 0.06f, 0.903f, -1.58f), floatArrayOf(sx - 0.06f, 0.903f, -1.58f), col, PbrMeshBuilder.MAT_PAINT, 0.16f)
            }
        }

        // 4. Recessed Dark Carbon Rear Fascia Channel (around 3 inset rectangular tail lamps per side),
        // Matte Diffuser with vertical aero strakes, & Cream Plate
        body.quad(floatArrayOf(-0.92f - wide, 0.50f, -2.14f), floatArrayOf(0.92f + wide, 0.50f, -2.14f), floatArrayOf(0.92f + wide, 0.80f, -2.14f), floatArrayOf(-0.92f - wide, 0.80f, -2.14f), trimCarbon, PbrMeshBuilder.MAT_MATTE, 0.78f)
        // Outer recessed lamp bezel walls framing left/right tri-element light cavities
        for (d in floatArrayOf(-1f, 1f)) {
            body.quad(floatArrayOf(d * 0.37f, 0.56f, -2.14f), floatArrayOf(d * 0.91f, 0.56f, -2.14f), floatArrayOf(d * 0.93f, 0.74f, -2.14f), floatArrayOf(d * 0.39f, 0.74f, -2.14f), 0xFF0A0B0E.toInt(), PbrMeshBuilder.MAT_MATTE, 0.84f)
        }
        // Diffuser + Lower Splitter + Side Skirts (Rubber/Carbon Matte roughness 0.80)
        body.quad(floatArrayOf(-1.02f - wide, 0.12f, -2.25f), floatArrayOf(1.02f + wide, 0.12f, -2.25f), floatArrayOf(0.99f + wide, 0.36f, -2.18f), floatArrayOf(-0.99f - wide, 0.36f, -2.18f), trimCarbon, PbrMeshBuilder.MAT_MATTE, 0.80f)
        body.quad(floatArrayOf(-0.26f, 0.38f, -2.186f), floatArrayOf(0.26f, 0.38f, -2.186f), floatArrayOf(0.26f, 0.50f, -2.186f), floatArrayOf(-0.26f, 0.50f, -2.186f), creamPlate, PbrMeshBuilder.MAT_MATTE, 0.65f)
        for (r in floatArrayOf(-0.36f, -0.22f, -0.09f, 0.09f, 0.22f, 0.36f)) {
            body.addBox(r - 0.014f, r + 0.014f, 0.12f, 0.28f, -2.26f, -2.16f, trimCarbon, PbrMeshBuilder.MAT_MATTE, 0.82f)
        }
        // Side aero carbon skirts
        for (d in floatArrayOf(-1f, 1f)) {
            body.addBox(d * (1.01f + wide) - (if (d > 0) 0.06f else 0f), d * (1.01f + wide) + (if (d < 0) 0.06f else 0f), 0.13f, 0.19f, -1.0f, 1.0f, trimCarbon, PbrMeshBuilder.MAT_MATTE, 0.80f)
        }

        // 5. Black Cambered Rear Wing Supported by Two Brushed-Metal Brackets
        // Wing main foil (satin carbon/black) + beveled endplates
        val wingTipCol = 0xFF17191E.toInt()
        body.quad(floatArrayOf(-1.04f - wide, wingH, -2.02f), floatArrayOf(1.04f + wide, wingH, -2.02f), floatArrayOf(1.00f + wide, wingH + 0.028f, -1.72f), floatArrayOf(-1.00f - wide, wingH + 0.028f, -1.72f), wingTipCol, PbrMeshBuilder.MAT_MATTE, 0.44f)
        body.quad(floatArrayOf(-1.04f - wide, wingH - 0.030f, -2.01f), floatArrayOf(1.04f + wide, wingH - 0.030f, -2.01f), floatArrayOf(1.04f + wide, wingH + 0.004f, -2.02f), floatArrayOf(-1.04f - wide, wingH + 0.004f, -2.02f), wingTipCol, PbrMeshBuilder.MAT_MATTE, 0.44f)
        for (d in floatArrayOf(-1f, 1f)) {
            val ex = d * (1.05f + wide)
            body.addBox(ex - 0.02f, ex + 0.02f, wingH - 0.075f, wingH + 0.065f, -2.05f, -1.68f, wingTipCol, PbrMeshBuilder.MAT_MATTE, 0.48f)
            // Brushed Metal Twin Mounting Brackets (Swan-neck uprights + deck foot)
            val bx = d * 0.56f
            body.addBox(bx - 0.018f, bx + 0.018f, 0.875f, wingH + 0.01f, -1.93f, -1.78f, brushedMetal, PbrMeshBuilder.MAT_METAL, 0.36f)
            body.addBox(bx - 0.035f, bx + 0.035f, 0.870f, 0.900f, -1.95f, -1.76f, brushedMetal, PbrMeshBuilder.MAT_METAL, 0.38f)
        }

        // 6. Four 3D Hollow Tubular Exhausts (Brushed Metal Rim + Dark Hollow Inner Bores)
        if (!isGhost) {
            for (d in floatArrayOf(-1f, 1f)) {
                for (i in 0..1) {
                    val cx = d * (0.53f + i * 0.175f)
                    addHollowExhaust(body, cx, 0.195f, zFront = -2.14f, zRear = -2.295f, rOuter = 0.068f, rInner = 0.052f, metalCol = brushedMetal, boreCol = exhaustBore)
                }
            }
        }

        // 7. Dark Tinted Automotive Glass Layer (drawn blended over recessed interior depth!)
        val glassCol = if (isGhost) pureCoat else 0xC8091016.toInt()
        glass.quad(floatArrayOf(-0.62f, roofH - 0.02f, 0.56f), floatArrayOf(0.62f, roofH - 0.02f, 0.56f), floatArrayOf(0.75f, 0.80f, 1.40f), floatArrayOf(-0.75f, 0.80f, 1.40f), glassCol, PbrMeshBuilder.MAT_GLASS, 0.04f)
        glass.quad(floatArrayOf(-0.71f, 0.88f, -1.62f), floatArrayOf(0.71f, 0.88f, -1.62f), floatArrayOf(0.58f, roofH - 0.025f, -0.36f), floatArrayOf(-0.58f, roofH - 0.025f, -0.36f), glassCol, PbrMeshBuilder.MAT_GLASS, 0.04f)
        for (d in floatArrayOf(-1f, 1f)) {
            glass.quad(
                floatArrayOf(d * 0.77f, 0.82f, -1.24f),
                floatArrayOf(d * 0.62f, roofH - 0.03f, -0.30f),
                floatArrayOf(d * 0.62f, roofH - 0.05f, 0.52f),
                floatArrayOf(d * 0.81f, 0.80f, 1.24f),
                glassCol, PbrMeshBuilder.MAT_GLASS, 0.04f,
            )
        }

        return EmberPbrCarMeshes(body, glass)
    }

    /**
     * Generates three inset rectangular tail lamps per side seated inside the dark rear channel,
     * keeping running glow distinct from bright braking illumination + center deck third brake light.
     */
    fun buildTaillights(braking: Boolean): PbrMeshBuilder {
        val m = PbrMeshBuilder(initialFloats = 2048, negateZ = true)
        val mainCol = if (braking) 0xFFFF5A32.toInt() else 0xFFB81214.toInt()
        val coreCol = if (braking) 0xFFFFE5B8.toInt() else 0xFFFF2C20.toInt()
        for (d in floatArrayOf(-1f, 1f)) {
            for (l in 0..2) {
                val cx = d * (0.45f + l * 0.172f)
                val x0 = cx - 0.056f
                val x1 = cx + 0.056f
                val y0 = 0.595f
                val y1 = 0.705f
                // Inset bevel frame + illuminated LED rectangle slightly recessed at z = -2.148..-2.156
                m.quad(floatArrayOf(x0, y0, -2.152f), floatArrayOf(x1, y0, -2.152f), floatArrayOf(x1, y1, -2.152f), floatArrayOf(x0, y1, -2.152f), mainCol, PbrMeshBuilder.MAT_EMISSIVE, 0.25f)
                m.quad(floatArrayOf(x0 + 0.012f, y0 + 0.022f, -2.158f), floatArrayOf(x1 - 0.012f, y0 + 0.022f, -2.158f), floatArrayOf(x1 - 0.012f, y1 - 0.022f, -2.158f), floatArrayOf(x0 + 0.012f, y1 - 0.022f, -2.158f), coreCol, PbrMeshBuilder.MAT_EMISSIVE, 0.20f)
            }
        }
        if (braking) {
            m.quad(
                floatArrayOf(-0.26f, 0.875f, -1.62f),
                floatArrayOf(0.26f, 0.875f, -1.62f),
                floatArrayOf(0.26f, 0.896f, -1.62f),
                floatArrayOf(-0.26f, 0.896f, -1.62f),
                0xFFFF3018.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f,
            )
        }
        return m
    }

    /**
     * Generates a 24-segment dark multi-spoke wheel with visible curved rubber sidewall,
     * grooved tread, 10 dark metallic Y/split blades, center lug cap, and inner slotted brake disc + caliper.
     */
    fun buildWheel(metalColor: Int = 0xFF3E444E.toInt()): PbrMeshBuilder {
        val m = PbrMeshBuilder(initialFloats = 4096, negateZ = false)
        val segs = 24
        val rOuter = 0.365f
        val rShoulder = 0.335f
        val rBead = 0.242f
        val rRimInner = 0.215f
        val halfTread = 0.145f
        val halfSidewall = 0.162f
        val treadCol = 0xFF14161A.toInt()
        val sidewallCol = 0xFF1C1F25.toInt()
        val barrelDark = 0xFF121418.toInt()
        val spokeCol = metalColor
        val discCol = 0xFF8B929C.toInt()
        val caliperCol = 0xFFA8181A.toInt()

        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)

            // Outer grooved rubber tread (linear roughness 0.84)
            m.quad(
                floatArrayOf(-halfTread, s0 * rOuter, c0 * rOuter),
                floatArrayOf(halfTread, s0 * rOuter, c0 * rOuter),
                floatArrayOf(halfTread, s1 * rOuter, c1 * rOuter),
                floatArrayOf(-halfTread, s1 * rOuter, c1 * rOuter),
                if (i % 2 == 0) treadCol else 0xFF191C21.toInt(),
                PbrMeshBuilder.MAT_MATTE, 0.84f,
            )

            // Both outer & inner visible rubber shoulders + matte sidewalls (linear roughness 0.78)
            for (sxSign in floatArrayOf(-1f, 1f)) {
                val xT = sxSign * halfTread
                val xS = sxSign * halfSidewall
                val xRim = sxSign * (halfTread - 0.01f)
                // Rounded tread-to-sidewall shoulder bevel
                m.quad(
                    floatArrayOf(xT, s0 * rOuter, c0 * rOuter),
                    floatArrayOf(xS, s0 * rShoulder, c0 * rShoulder),
                    floatArrayOf(xS, s1 * rShoulder, c1 * rShoulder),
                    floatArrayOf(xT, s1 * rOuter, c1 * rOuter),
                    treadCol, PbrMeshBuilder.MAT_MATTE, 0.82f,
                )
                // Visible matte rubber sidewall ring between shoulder and rim bead
                m.quad(
                    floatArrayOf(xS, s0 * rShoulder, c0 * rShoulder),
                    floatArrayOf(xRim, s0 * rBead, c0 * rBead),
                    floatArrayOf(xRim, s1 * rBead, c1 * rBead),
                    floatArrayOf(xS, s1 * rShoulder, c1 * rShoulder),
                    sidewallCol, PbrMeshBuilder.MAT_MATTE, 0.78f,
                )
                // Alloy rim outer barrel & dark interior wheel well barrel
                val xDeep = sxSign * (halfTread - 0.065f)
                m.quad(
                    floatArrayOf(xRim, s0 * rBead, c0 * rBead),
                    floatArrayOf(xDeep, s0 * rRimInner, c0 * rRimInner),
                    floatArrayOf(xDeep, s1 * rRimInner, c1 * rRimInner),
                    floatArrayOf(xRim, s1 * rBead, c1 * rBead),
                    barrelDark, PbrMeshBuilder.MAT_METAL, 0.42f,
                )
            }

            // Internal metallic brake disc behind spokes (linear roughness 0.36) + red caliper segment
            val rDisc = 0.172f
            for (dx in floatArrayOf(-0.075f, 0.075f)) {
                val dc = if (i % 6 == 0) 0xFF6B727C.toInt() else discCol
                m.tri(
                    floatArrayOf(dx, 0f, 0f),
                    floatArrayOf(dx, s0 * rDisc, c0 * rDisc),
                    floatArrayOf(dx, s1 * rDisc, c1 * rDisc),
                    dc, PbrMeshBuilder.MAT_METAL, 0.36f,
                )
                if (i in 2..4 || i in 14..16) {
                    val xCal = dx + (if (dx > 0) 0.015f else -0.015f)
                    m.tri(
                        floatArrayOf(xCal, s0 * 0.105f, c0 * 0.105f),
                        floatArrayOf(xCal, s0 * 0.188f, c0 * 0.188f),
                        floatArrayOf(xCal, s1 * 0.188f, c1 * 0.188f),
                        caliperCol, PbrMeshBuilder.MAT_PAINT, 0.30f,
                    )
                }
            }
        }

        // 10 Dark Metallic Split Spokes + Center Hub Cap on both outer wheel faces
        for (sxSign in floatArrayOf(-1f, 1f)) {
            val xOut = sxSign * (halfTread - 0.014f)
            val xIn = sxSign * (halfTread - 0.040f)
            for (k in 0 until 10) {
                val a = (2.0 * PI * k / 10.0).toFloat()
                val perpA = a + (PI * 0.5).toFloat()
                val halfB = 0.018f
                val dx = cos(perpA) * halfB; val dy = sin(perpA) * halfB
                val ax = sin(a) * rRimInner; val ay = cos(a) * rRimInner
                val bx = sin(a) * 0.055f; val by = cos(a) * 0.055f
                m.quad(
                    floatArrayOf(xOut, bx - dy, by - dx),
                    floatArrayOf(xOut, bx + dy, by + dx),
                    floatArrayOf(xOut, ax + dy * 0.7f, ay + dx * 0.7f),
                    floatArrayOf(xOut, ax - dy * 0.7f, ay - dx * 0.7f),
                    spokeCol, PbrMeshBuilder.MAT_METAL, 0.34f,
                )
                // Slight spoke side thickness for 3D shadow catch
                m.quad(
                    floatArrayOf(xIn, bx - dy, by - dx),
                    floatArrayOf(xOut, bx - dy, by - dx),
                    floatArrayOf(xOut, ax - dy * 0.7f, ay - dx * 0.7f),
                    floatArrayOf(xIn, ax - dy * 0.7f, ay - dx * 0.7f),
                    0xFF1F232A.toInt(), PbrMeshBuilder.MAT_METAL, 0.44f,
                )
            }
            // Center alloy hub + lug ring
            for (i in 0 until 10) {
                val a0 = (2.0 * PI * i / 10.0).toFloat()
                val a1 = (2.0 * PI * (i + 1) / 10.0).toFloat()
                m.tri(
                    floatArrayOf(xOut + sxSign * 0.006f, 0f, 0f),
                    floatArrayOf(xOut, sin(a0) * 0.068f, cos(a0) * 0.068f),
                    floatArrayOf(xOut, sin(a1) * 0.068f, cos(a1) * 0.068f),
                    0xFF1C1F26.toInt(), PbrMeshBuilder.MAT_METAL, 0.36f,
                )
            }
        }
        return m
    }

    private fun addHollowExhaust(
        m: PbrMeshBuilder,
        cx: Float, cy: Float, zFront: Float, zRear: Float,
        rOuter: Float, rInner: Float, metalCol: Int, boreCol: Int,
    ) {
        val segs = 12
        for (i in 0 until segs) {
            val a0 = (2.0 * PI * i / segs).toFloat()
            val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val xo0 = cx + c0 * rOuter; val yo0 = cy + s0 * rOuter
            val xo1 = cx + c1 * rOuter; val yo1 = cy + s1 * rOuter
            val xi0 = cx + c0 * rInner; val yi0 = cy + s0 * rInner
            val xi1 = cx + c1 * rInner; val yi1 = cy + s1 * rInner
            // Outer brushed metallic barrel
            m.quad(floatArrayOf(xo0, yo0, zFront), floatArrayOf(xo1, yo1, zFront), floatArrayOf(xo1, yo1, zRear), floatArrayOf(xo0, yo0, zRear), metalCol, PbrMeshBuilder.MAT_METAL, 0.32f)
            // Rolled metallic rear lip ring
            m.quad(floatArrayOf(xo0, yo0, zRear), floatArrayOf(xo1, yo1, zRear), floatArrayOf(xi1, yi1, zRear), floatArrayOf(xi0, yi0, zRear), metalCol, PbrMeshBuilder.MAT_METAL, 0.30f)
            // Recessed matte soot inner bore wall
            m.quad(floatArrayOf(xi1, yi1, zRear), floatArrayOf(xi1, yi1, zFront), floatArrayOf(xi0, yi0, zFront), floatArrayOf(xi0, yi0, zRear), boreCol, PbrMeshBuilder.MAT_MATTE, 0.90f)
            // Deep back-cap inside pipe so zero see-through
            m.tri(floatArrayOf(cx, cy, zFront), floatArrayOf(xi0, yi0, zFront), floatArrayOf(xi1, yi1, zFront), boreCol, PbrMeshBuilder.MAT_MATTE, 0.90f)
        }
    }

    private fun buildSuvBody(
        body: PbrMeshBuilder, glass: PbrMeshBuilder,
        coat: Int, carbon: Int, well: Int, metal: Int, bore: Int, plate: Int, edge: Int,
        wide: Float, isGhost: Boolean, decal: EmberDecalStyle, isPolice: Boolean,
    ) {
        val hardTop = if (isGhost) coat else if (isPolice) 0xFFFFFFFF.toInt() else 0xFF1A1E24.toInt()
        val smooth = SmoothGroupCollector(PbrMeshBuilder.MAT_PAINT, 0.20f)
        fun sym(a: FloatArray, b: FloatArray, c: FloatArray, d: FloatArray, col: Int = coat) {
            smooth.addQuad(a, b, c, d, col)
            smooth.addQuad(floatArrayOf(-b[0], b[1], b[2]), floatArrayOf(-a[0], a[1], a[2]), floatArrayOf(-d[0], d[1], d[2]), floatArrayOf(-c[0], c[1], c[2]), col)
        }
        smooth.addQuad(floatArrayOf(-0.96f - wide, 1.05f, 0.55f), floatArrayOf(0.96f + wide, 1.05f, 0.55f), floatArrayOf(0.94f + wide, 0.98f, 2.02f), floatArrayOf(-0.94f - wide, 0.98f, 2.02f), coat)
        sym(floatArrayOf(1.02f + wide, 0.36f, -2.02f), floatArrayOf(1.02f + wide, 1.08f, -2.02f), floatArrayOf(0.98f + wide, 1.05f, 2.00f), floatArrayOf(0.98f + wide, 0.36f, 2.00f))
        smooth.addQuad(floatArrayOf(-1.00f - wide, 0.42f, -2.14f), floatArrayOf(1.00f + wide, 0.42f, -2.14f), floatArrayOf(0.98f + wide, 1.10f, -2.10f), floatArrayOf(-0.98f - wide, 1.10f, -2.10f), if (isPolice) 0xFFFFFFFF.toInt() else coat)
        smooth.flushInto(body)

        body.addBox(-0.88f, 0.88f, 1.72f, 1.78f, -1.68f, 0.42f, hardTop, PbrMeshBuilder.MAT_MATTE, 0.72f)
        body.addBox(-1.08f - wide, 1.08f + wide, 0.24f, 0.43f, -2.22f, -2.10f, carbon, PbrMeshBuilder.MAT_MATTE, 0.82f)
        for (d in floatArrayOf(-1f, 1f)) {
            body.addBox(d * (1.03f + wide) - 0.05f, d * (1.03f + wide) + 0.05f, 0.32f, 0.56f, -2.02f, 1.98f, well, PbrMeshBuilder.MAT_MATTE, 0.86f)
        }
        body.quad(floatArrayOf(-0.62f, 0.50f, -2.15f), floatArrayOf(-0.20f, 0.50f, -2.15f), floatArrayOf(-0.20f, 0.66f, -2.15f), floatArrayOf(-0.62f, 0.66f, -2.15f), plate, PbrMeshBuilder.MAT_MATTE, 0.65f)
        if (!isGhost) {
            addHollowExhaust(body, -0.68f, 0.22f, -2.10f, -2.25f, 0.06f, 0.045f, metal, bore)
            addHollowExhaust(body, 0.68f, 0.22f, -2.10f, -2.25f, 0.06f, 0.045f, metal, bore)
        }
        if (decal != EmberDecalStyle.NONE) {
            body.quad(floatArrayOf(-0.32f, 1.79f, -1.5f), floatArrayOf(0.32f, 1.79f, -1.5f), floatArrayOf(0.32f, 1.79f, 0.3f), floatArrayOf(-0.32f, 1.79f, 0.3f), edge, PbrMeshBuilder.MAT_PAINT, 0.24f)
        }
        val gCol = if (isGhost) coat else 0xCC0A1016.toInt()
        glass.quad(floatArrayOf(-0.84f, 1.74f, 0.42f), floatArrayOf(0.84f, 1.74f, 0.42f), floatArrayOf(0.90f, 1.08f, 1.04f), floatArrayOf(-0.90f, 1.08f, 1.04f), gCol, PbrMeshBuilder.MAT_GLASS, 0.04f)
        glass.quad(floatArrayOf(-0.82f, 1.12f, -1.96f), floatArrayOf(0.82f, 1.12f, -1.96f), floatArrayOf(0.82f, 1.72f, -1.68f), floatArrayOf(-0.82f, 1.72f, -1.68f), gCol, PbrMeshBuilder.MAT_GLASS, 0.04f)
    }
}
