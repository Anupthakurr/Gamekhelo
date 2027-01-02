package com.duelarena.app.ember

import android.content.Context
import android.opengl.GLES30
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.pow

/**
 * Uploaded GPU buffers for a glTF 2.0 binary (`Ember_GT.glb` / `Ember_GT_Lite.glb`).
 * Splits body paint (`01_Mica_Red`) and brake lamps (`08_Brake`) into independent VBOs
 * so a single shared mesh supports every car paint swatch and isolated per-car braking state.
 */
internal class EmberGlbCarAsset(
    val paintVbo: Int,
    val paintVerts: Int,
    val staticBodyVbo: Int,
    val staticBodyVerts: Int,
    val brakeVbo: Int,
    val brakeVerts: Int,
    val wheels: List<EmberGlbWheel>,
) {
    fun release() {
        val ids = intArrayOf(paintVbo, staticBodyVbo, brakeVbo)
        GLES30.glDeleteBuffers(ids.size, ids, 0)
        for (w in wheels) {
            if (w.vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(w.vbo), 0)
        }
    }
}

internal data class EmberGlbWheel(
    val name: String,
    val offsetX: Float,
    val offsetY: Float,
    val offsetZ: Float,
    val isFront: Boolean,
    val vbo: Int,
    val vertCount: Int,
)

/**
 * Zero-dependency glTF 2.0 binary (`.glb`) loader for solid-PBR vehicle assets
 * using `POSITION` (float32 VEC3), `NORMAL` (float32 VEC3), and `indices` (uint16/uint32 SCALAR).
 * Converts vertices directly into `EmberGlRenderer`'s 14-float interleaved VBO layout.
 */
internal object EmberGlbLoader {
    private const val TAG = "EmberGlbLoader"
    private const val GLB_MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942 // "BIN\0"
    const val ROLLING_RADIUS_M = 0.351f

    fun loadCarFromAssets(context: Context, assetPath: String): EmberGlbCarAsset? {
        return try {
            val raw = context.assets.open(assetPath).use { it.readBytes() }
            parseAndUpload(raw)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load GLB asset $assetPath: ${e.message}")
            null
        }
    }

    private fun parseAndUpload(bytes: ByteArray): EmberGlbCarAsset? {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 20 || bb.int != GLB_MAGIC) return null
        val version = bb.int
        if (version != 2) return null
        bb.int // total length

        val jsonLen = bb.int
        if (bb.int != CHUNK_JSON || jsonLen <= 0 || 20 + jsonLen > bytes.size) return null
        val jsonStr = String(bytes, 20, jsonLen, Charsets.UTF_8)
        val gltf = JSONObject(jsonStr)

        var binOffset = 20 + jsonLen
        if (binOffset + 8 > bytes.size) return null
        bb.position(binOffset)
        val binLen = bb.int
        if (bb.int != CHUNK_BIN || binLen <= 0 || binOffset + 8 + binLen > bytes.size) return null
        binOffset += 8

        val bufferViews = gltf.getJSONArray("bufferViews")
        val accessors = gltf.getJSONArray("accessors")
        val materials = gltf.optJSONArray("materials") ?: JSONArray()
        val meshes = gltf.getJSONArray("meshes")
        val nodes = gltf.getJSONArray("nodes")

        fun readFloats(accIdx: Int): FloatArray {
            val acc = accessors.getJSONObject(accIdx)
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val count = acc.getInt("count")
            val byteStride = bv.optInt("byteStride", 0)
            val base = binOffset + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            val out = FloatArray(count * 3)
            val step = if (byteStride >= 12) byteStride else 12
            var p = base
            var o = 0
            for (i in 0 until count) {
                bb.position(p)
                out[o++] = bb.float
                out[o++] = bb.float
                out[o++] = bb.float
                p += step
            }
            return out
        }

        fun readIndices(accIdx: Int): IntArray {
            val acc = accessors.getJSONObject(accIdx)
            val bv = bufferViews.getJSONObject(acc.getInt("bufferView"))
            val count = acc.getInt("count")
            val compType = acc.getInt("componentType")
            val base = binOffset + bv.optInt("byteOffset", 0) + acc.optInt("byteOffset", 0)
            bb.position(base)
            val out = IntArray(count)
            when (compType) {
                5123 -> for (i in 0 until count) out[i] = bb.short.toInt() and 0xFFFF
                5125 -> for (i in 0 until count) out[i] = bb.int
                5121 -> for (i in 0 until count) out[i] = bb.get().toInt() and 0xFF
                else -> return IntArray(0)
            }
            return out
        }

        fun linearToSrgb(c: Float): Float = c.coerceIn(0f, 1f).pow(1f / 2.2f)

        data class MatSpec(
            val name: String,
            val r: Float,
            val g: Float,
            val b: Float,
            val a: Float,
            val matId: Float,
            val rough: Float,
        )

        fun resolveMaterial(matIdx: Int): MatSpec {
            if (matIdx < 0 || matIdx >= materials.length()) {
                return MatSpec("default", 0.5f, 0.5f, 0.5f, 1f, PbrMeshBuilder.MAT_MATTE, 0.65f)
            }
            val m = materials.getJSONObject(matIdx)
            val name = m.optString("name", "")
            val pbr = m.optJSONObject("pbrMetallicRoughness") ?: JSONObject()
            val baseArr = pbr.optJSONArray("baseColorFactor")
            val emArr = m.optJSONArray("emissiveFactor")
            val metallic = pbr.optDouble("metallicFactor", 0.0).toFloat()
            val baseRough = pbr.optDouble("roughnessFactor", 0.5).toFloat()
            val cc = m.optJSONObject("extensions")?.optJSONObject("KHR_materials_clearcoat")
            val ccRough = cc?.optDouble("clearcoatRoughnessFactor", baseRough.toDouble())?.toFloat() ?: baseRough

            val lr = baseArr?.optDouble(0, 0.5)?.toFloat() ?: 0.5f
            val lg = baseArr?.optDouble(1, 0.5)?.toFloat() ?: 0.5f
            val lb = baseArr?.optDouble(2, 0.5)?.toFloat() ?: 0.5f
            val la = baseArr?.optDouble(3, 1.0)?.toFloat() ?: 1.0f

            return when (name) {
                // Store neutral white so uTint sets exact per-car/swatch paint color cleanly in one shared VBO
                "01_Mica_Red" -> MatSpec(name, 1f, 1f, 1f, 1f, PbrMeshBuilder.MAT_PAINT, ccRough.coerceIn(0.12f, 0.24f))
                // Store neutral white so uTint dims to running light vs bright brake light per vehicle
                "08_Brake" -> MatSpec(name, 1f, 1f, 1f, 1f, PbrMeshBuilder.MAT_EMISSIVE, 0.25f)
                "09_Headlamp" -> {
                    val er = emArr?.optDouble(0, lr.toDouble())?.toFloat() ?: lr
                    val eg = emArr?.optDouble(1, lg.toDouble())?.toFloat() ?: lg
                    val eb = emArr?.optDouble(2, lb.toDouble())?.toFloat() ?: lb
                    MatSpec(name, linearToSrgb(er), linearToSrgb(eg), linearToSrgb(eb), 1f, PbrMeshBuilder.MAT_EMISSIVE, 0.20f)
                }
                "04_Smoked_Glass" -> MatSpec(name, linearToSrgb(lr), linearToSrgb(lg), linearToSrgb(lb), 1f, PbrMeshBuilder.MAT_GLASS, 0.14f)
                "07_Lens" -> MatSpec(name, linearToSrgb(lr), linearToSrgb(lg), linearToSrgb(lb), 1f, PbrMeshBuilder.MAT_PAINT, 0.18f)
                "10_Rubber" -> MatSpec(name, linearToSrgb(lr), linearToSrgb(lg), linearToSrgb(lb), 1f, PbrMeshBuilder.MAT_MATTE, 0.82f)
                else -> {
                    val matId = if (metallic >= 0.50f) PbrMeshBuilder.MAT_METAL else PbrMeshBuilder.MAT_MATTE
                    val rVal = if (matId == PbrMeshBuilder.MAT_METAL) baseRough.coerceIn(0.22f, 0.48f) else baseRough.coerceIn(0.45f, 0.90f)
                    MatSpec(name, linearToSrgb(lr), linearToSrgb(lg), linearToSrgb(lb), la, matId, rVal)
                }
            }
        }

        class VertAccum(capFloats: Int = 16384) {
            var data = FloatArray(capFloats)
            var count = 0
            fun push(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, m: MatSpec) {
                if (count + 14 > data.size) data = data.copyOf(data.size * 2)
                data[count++] = x; data[count++] = y; data[count++] = z
                data[count++] = nx; data[count++] = ny; data[count++] = nz
                data[count++] = m.r; data[count++] = m.g; data[count++] = m.b; data[count++] = m.a
                data[count++] = 0f; data[count++] = 0f; data[count++] = m.matId; data[count++] = m.rough
            }
            val vertexCount: Int get() = count / 14
            fun upload(): Int {
                if (count == 0) return 0
                val ids = IntArray(1)
                GLES30.glGenBuffers(1, ids, 0)
                val fb: FloatBuffer = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
                fb.put(data, 0, count)
                fb.position(0)
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, count * 4, fb, GLES30.GL_STATIC_DRAW)
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
                return ids[0]
            }
        }

        fun appendPrimitive(prim: JSONObject, target: VertAccum) {
            val attrs = prim.getJSONObject("attributes")
            val pos = readFloats(attrs.getInt("POSITION"))
            val norm = readFloats(attrs.getInt("NORMAL"))
            val mat = resolveMaterial(prim.optInt("material", -1))
            if (prim.has("indices")) {
                val idx = readIndices(prim.getInt("indices"))
                for (i in idx) {
                    val o = i * 3
                    target.push(pos[o], pos[o + 1], pos[o + 2], norm[o], norm[o + 1], norm[o + 2], mat)
                }
            } else {
                var o = 0
                while (o + 2 < pos.size) {
                    target.push(pos[o], pos[o + 1], pos[o + 2], norm[o], norm[o + 1], norm[o + 2], mat)
                    o += 3
                }
            }
        }

        val paintAcc = VertAccum(32768)
        val staticAcc = VertAccum(65536)
        val brakeAcc = VertAccum(8192)
        val wheelList = ArrayList<EmberGlbWheel>(4)

        for (ni in 0 until nodes.length()) {
            val node = nodes.getJSONObject(ni)
            val nodeName = node.optString("name", "")
            val meshIdx = node.optInt("mesh", -1)
            if (meshIdx < 0) continue
            val prims = meshes.getJSONObject(meshIdx).getJSONArray("primitives")

            if (nodeName == "Body") {
                for (pi in 0 until prims.length()) {
                    val prim = prims.getJSONObject(pi)
                    val matName = prim.optInt("material", -1).let {
                        if (it in 0 until materials.length()) materials.getJSONObject(it).optString("name", "") else ""
                    }
                    when (matName) {
                        "01_Mica_Red" -> appendPrimitive(prim, paintAcc)
                        "08_Brake" -> appendPrimitive(prim, brakeAcc)
                        else -> appendPrimitive(prim, staticAcc)
                    }
                }
            } else if (nodeName.startsWith("Wheel_")) {
                val t = node.optJSONArray("translation")
                val tx = t?.optDouble(0, 0.0)?.toFloat() ?: 0f
                val ty = t?.optDouble(1, ROLLING_RADIUS_M.toDouble())?.toFloat() ?: ROLLING_RADIUS_M
                val tz = t?.optDouble(2, 0.0)?.toFloat() ?: 0f
                val wAcc = VertAccum(16384)
                for (pi in 0 until prims.length()) appendPrimitive(prims.getJSONObject(pi), wAcc)
                wheelList += EmberGlbWheel(
                    name = nodeName,
                    offsetX = tx,
                    offsetY = ty,
                    offsetZ = tz,
                    isFront = nodeName.contains("F"),
                    vbo = wAcc.upload(),
                    vertCount = wAcc.vertexCount,
                )
            }
        }

        if (staticAcc.vertexCount == 0 && paintAcc.vertexCount == 0) return null
        return EmberGlbCarAsset(
            paintVbo = paintAcc.upload(),
            paintVerts = paintAcc.vertexCount,
            staticBodyVbo = staticAcc.upload(),
            staticBodyVerts = staticAcc.vertexCount,
            brakeVbo = brakeAcc.upload(),
            brakeVerts = brakeAcc.vertexCount,
            wheels = wheelList,
        )
    }
}
