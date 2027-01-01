package com.duelarena.app

import com.duelarena.app.ember.EmberCarMeshBuilder
import com.duelarena.app.ember.EmberSceneryBuilder
import com.duelarena.app.ember.PbrMeshBuilder
import com.duelarena.core.EmberBodyShape
import com.duelarena.core.EmberEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class EmberVisualCorrectionTest {

    @Test
    fun `ruby gt coupe mesh has pure srgb base coat smooth normals pbr materials glass depth and hollow exhausts`() {
        val spec = EmberEngine.carSpecById("gt_ember")
        val meshes = EmberCarMeshBuilder.buildCarBody(
            specId = spec.id,
            skin = spec.skinColors,
            shape = spec.shape,
            isGhost = false,
            defaultPaintIdx = 0,
        )
        val bodyBuf = meshes.bodyOpaque.toFloatBuffer()
        val glassBuf = meshes.glassLayer.toFloatBuffer()
        assertTrue("Coupe body should have dense sculpted geometry", meshes.bodyOpaque.vertexCount > 600)
        assertTrue("Glass layer should exist over dark interior cavity", meshes.glassLayer.vertexCount >= 18)

        var paintVerts = 0
        var metalVerts = 0
        var matteVerts = 0
        val distinctPaintNormals = HashSet<String>()
        for (v in 0 until meshes.bodyOpaque.vertexCount) {
            val base = v * 14
            val nx = bodyBuf[base + 3]
            val ny = bodyBuf[base + 4]
            val nz = bodyBuf[base + 5]
            val r = bodyBuf[base + 6]
            val g = bodyBuf[base + 7]
            val b = bodyBuf[base + 8]
            val matId = bodyBuf[base + 12]
            val rough = bodyBuf[base + 13]
            when (matId) {
                PbrMeshBuilder.MAT_PAINT -> {
                    paintVerts++
                    assertTrue("Clearcoat paint linear roughness must stay in 0.12..0.22 (was $rough)", rough in 0.12f..0.22f)
                    // Pure ruby base coat must not contain baked pale/orange highlights (g and b stay low)
                    assertTrue("Ruby paint base must avoid baked orange/white wash (r=$r g=$g b=$b)", r > 0.45f && g < 0.15f && b < 0.15f)
                    distinctPaintNormals += "${(nx * 20).toInt()},${(ny * 20).toInt()},${(nz * 20).toInt()}"
                }
                PbrMeshBuilder.MAT_METAL -> {
                    metalVerts++
                    assertTrue("Brushed metal linear roughness must stay in 0.30..0.48 (was $rough)", rough in 0.30f..0.48f)
                }
                PbrMeshBuilder.MAT_MATTE -> {
                    matteVerts++
                    assertTrue("Rubber/carbon/wing matte roughness must be well-bounded (was $rough)", rough in 0.40f..0.92f)
                }
            }
        }
        assertTrue("Expected sculpted clearcoat paint, metal brackets/exhausts, and matte wells", paintVerts > 100 && metalVerts > 100 && matteVerts > 100)
        assertTrue("Curved fenders & roof must generate smooth interpolated normals across directions", distinctPaintNormals.size >= 14)

        for (v in 0 until meshes.glassLayer.vertexCount) {
            val base = v * 14
            assertEquals(PbrMeshBuilder.MAT_GLASS, glassBuf[base + 12], 1e-4f)
            assertTrue("Automotive glass stays darker than sky reflection", glassBuf[base + 6] < 0.10f && glassBuf[base + 8] < 0.15f)
        }

        val idleLights = EmberCarMeshBuilder.buildTaillights(braking = false)
        val brakeLights = EmberCarMeshBuilder.buildTaillights(braking = true)
        assertTrue("Braking must activate third high-mount brake light in addition to 6 inset rear lamps", brakeLights.vertexCount > idleLights.vertexCount)
        assertEquals(72, idleLights.vertexCount) // 6 inset lamps * 2 layers * 6 verts each
    }

    @Test
    fun `multi spoke wheel mesh matches ground contact radius and pbr rubber vs metal bounds`() {
        val wheel = EmberCarMeshBuilder.buildWheel()
        val buf = wheel.toFloatBuffer()
        var maxR = 0f
        var rubberCount = 0
        var metalCount = 0
        for (v in 0 until wheel.vertexCount) {
            val base = v * 14
            val y = buf[base + 1]
            val z = buf[base + 2]
            val rad = sqrt(y * y + z * z)
            if (rad > maxR) maxR = rad
            val mat = buf[base + 12]
            val rough = buf[base + 13]
            if (mat == PbrMeshBuilder.MAT_MATTE) {
                rubberCount++
                assertTrue("Tyre tread/sidewall roughness must lie in 0.72..0.90 (was $rough)", rough in 0.72f..0.90f)
            } else if (mat == PbrMeshBuilder.MAT_METAL) {
                metalCount++
                assertTrue("Wheel spokes/brake disc metal roughness in 0.30..0.48 (was $rough)", rough in 0.30f..0.48f)
            }
        }
        assertEquals(0.365f, maxR, 0.004f)
        assertTrue("Wheel should include both rubber sidewall/tread and metallic spokes/disc", rubberCount > 100 && metalCount > 60)
    }

    @Test
    fun `breakwater lake asahi bend geometry emits matte asphalt stone retaining wall wbeam rail and steel water`() {
        val bw = EmberEngine.tracks[EmberEngine.BREAKWATER_TRACK_ID]
        val road = EmberEngine.makeRoad(bw, 1)
        val features = EmberEngine.featuresForTrack(bw)
        val built = EmberSceneryBuilder.buildTrackGeometry(bw, road, features, isNight = false, lowTier = false)

        assertTrue("Road geometry should be substantial", built.roadBuilder.vertexCount > 10_000)
        assertTrue("3D cedar/maple foliage and chevron signs should exist", built.foliageBuilder.vertexCount > 300)

        val buf = built.roadBuilder.toFloatBuffer()
        var sawAsphalt = false
        var sawWater = false
        var sawAtlasWall = false
        var sawMetalRail = false
        for (v in 0 until built.roadBuilder.vertexCount) {
            val base = v * 14
            val mat = buf[base + 12]
            val rough = buf[base + 13]
            when {
                abs(mat - PbrMeshBuilder.MAT_ASPHALT) < 0.05f -> {
                    sawAsphalt = true
                    assertTrue("Asphalt roughness should stay matte/damp (was $rough)", rough in 0.50f..0.90f)
                }
                abs(mat - PbrMeshBuilder.MAT_WATER) < 0.05f -> sawWater = true
                abs(mat - PbrMeshBuilder.MAT_ATLAS) < 0.05f -> sawAtlasWall = true
                abs(mat - PbrMeshBuilder.MAT_METAL) < 0.05f -> {
                    sawMetalRail = true
                    assertTrue("W-beam steel rail metal roughness in 0.25..0.52 (was $rough)", rough in 0.25f..0.52f)
                }
            }
        }
        assertTrue(
            "Breakwater first bend must contain asphalt=$sawAsphalt lake=$sawWater retainingWall=$sawAtlasWall steelRail=$sawMetalRail",
            sawAsphalt && sawWater && sawAtlasWall && sawMetalRail,
        )
    }
}
