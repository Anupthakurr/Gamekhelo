package com.duelarena.app.ember

import com.duelarena.core.EmberEngine
import com.duelarena.core.EmberFeatureKind
import com.duelarena.core.EmberLightKind
import com.duelarena.core.EmberM3Systems
import com.duelarena.core.EmberRoadFeature
import com.duelarena.core.EmberTrack
import com.duelarena.core.RoadNode
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

class BuiltTrackGeometry(
    val roadBuilder: PbrMeshBuilder,
    val roadStartByNode: IntArray,
    val roadCountByNode: IntArray,
    val foliageBuilder: EmberTexturedMeshBuilder,
    val foliageStartByNode: IntArray,
    val foliageCountByNode: IntArray,
    val trackNodeOffset: Int,
    val trackNodeCount: Int,
)

/**
 * Generates grounded 3D road, weathered stone retaining wall, galvanized W-beam rails,
 * 3D clustered cedar & maple forest (with simplified distant silhouettes), steel-blue Lake Asahi water,
 * sparse shoreline settlement, hazed forested mountain ridges, and snow-capped volcanic summit geometry.
 */
object EmberSceneryBuilder {

    fun buildTrackGeometry(
        track: EmberTrack,
        road: List<RoadNode>,
        trackFeatures: List<EmberRoadFeature>,
        isNight: Boolean,
        lowTier: Boolean,
    ): BuiltTrackGeometry {
        val trackId = track.id
        val trackLen = track.len
        val trackLights = EmberEngine.localLightsForTrack(track)
        val bakeLowNight = isNight && lowTier

        val trackNodeOffset = 80
        val maxS = min(trackLen + 280, road.size - trackNodeOffset - 3)
        val trackNodeCount = min(road.size, maxS + trackNodeOffset + 3)
        val roadStartByNode = IntArray(trackNodeCount)
        val roadCountByNode = IntArray(trackNodeCount)
        val foliageStartByNode = IntArray(trackNodeCount)
        val foliageCountByNode = IntArray(trackNodeCount)

        // Note: make sure volcanic summit at sVal=232 falls inside lookAheadSpan from 120..265m (232 is visible from 80..265m; add second mirror node or place at 256 so visible from both 120m & 171m!)
        val roadVerts = PbrMeshBuilder(initialFloats = 780_000, negateZ = false)
        val foliageVerts = EmberTexturedMeshBuilder(initialFloats = 260_000)

        var sVal = -80
        while (sVal <= maxS) {
            val idx0 = sVal + trackNodeOffset
            val idx1 = idx0 + 2
            if (idx1 >= road.size) break
            val q = road[idx0]
            val p = road[idx1]
            val even = ((sVal shr 1) and 1) == 0
            val sid = ((sVal % 12) + 12) % 12
            val sec = EmberEngine.sectorAt(track, sVal.toDouble())
            val inTunnel = sec.inTunnel
            val bridge = sec.isBridge

            // Open right shoreline across Breakwater (0..540m) and Lake Asahi opening (0..620m) so steel-blue lake & ridges stay clearly visible around the 171m bend
            val isBreakwaterView = trackId == EmberEngine.BREAKWATER_TRACK_ID && sVal in -40..540
            val lakeDir = when {
                isBreakwaterView -> 1
                trackId == 0 && sVal < 620 -> 1
                else -> sec.lakeDir
            }

            val vStartRoad = roadVerts.vertexCount
            val vStartFol = foliageVerts.vertexCount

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

            fun bakedNightCol(rgba: Int, xMid: Float): Int {
                if (!bakeLowNight) return rgba
                val rgb = EmberEngine.sampleLocalLightRgb(trackLights, sVal + 1.0, xMid.toDouble(), y = 0.25, visibility = 1.0)
                if (rgb[0] + rgb[1] + rgb[2] <= 0.01f) return rgba
                val aC = rgba ushr 24
                val rC = ((rgba ushr 16) and 0xFF) * (1f + rgb[0] * 1.45f)
                val gC = ((rgba ushr 8) and 0xFF) * (1f + rgb[1] * 1.45f)
                val bC = (rgba and 0xFF) * (1f + rgb[2] * 1.45f)
                return (aC shl 24) or (rC.toInt().coerceIn(0, 255) shl 16) or (gC.toInt().coerceIn(0, 255) shl 8) or bC.toInt().coerceIn(0, 255)
            }

            fun strip(
                a: Float, b: Float, hA: Float, hB: Float, rgba: Int,
                matId: Float = PbrMeshBuilder.MAT_MATTE,
                roughness: Float = 0.84f,
                yBump: Float = 0f,
                uScale: Float = 0.25f,
                vScale: Float = 0.25f,
                uvOffsetU: Float = 0f,
                uvOffsetV: Float = 0f,
            ) {
                val c = bakedNightCol(rgba, (a + b) * 0.5f)
                val u0 = uvOffsetU + a * uScale
                val u1 = uvOffsetU + b * uScale
                val v0 = uvOffsetV + sVal * vScale
                val v1 = uvOffsetV + (sVal + 2f) * vScale
                roadVerts.quad(
                    pQ(a, hA + yBump), pQ(b, hB + yBump), pP(b, hB + yBump), pP(a, hA + yBump),
                    c, matId, roughness,
                    uvA = floatArrayOf(u0, v0), uvB = floatArrayOf(u1, v0),
                    uvC = floatArrayOf(u1, v1), uvD = floatArrayOf(u0, v1),
                )
            }

            // ------------------------------------------------------------------
            // 1. LEFT & RIGHT SHOULDERS, RETAINING WALL, STEEL-BLUE LAKE, FAR SETTLEMENT & RIDGES
            // ------------------------------------------------------------------
            for (dir in intArrayOf(-1, 1)) {
                val df = dir.toFloat()
                if (!bridge && lakeDir != dir && trackId != EmberEngine.FOUNDRY_TRACK_ID && trackId != EmberEngine.STUNT_TRACK_ID) {
                    // Suppress overhanging slope on Lake Asahi lakeside tunnel approach/shell so no green strip floats above water
                    val suppressLakesideTunnelSlope = trackId == 0 && dir == 1 && sVal in 600..850
                    if (suppressLakesideTunnelSlope) {
                        // Grounded rock/concrete tunnel embankment dropping cleanly into Lake Asahi (no floating green overhang!)
                        val lakeDropQ = min(-1.85f, -1.85f - q.y.toFloat())
                        val lakeDropP = min(-1.85f, -1.85f - p.y.toFloat())
                        val portalButtress = if (inTunnel) 0xFF3E434B.toInt() else 0xFF565955.toInt()
                        roadVerts.quad(pQ(6.55f, 0.0f), pQ(8.9f, lakeDropQ), pP(8.9f, lakeDropP), pP(6.55f, 0.0f), portalButtress, PbrMeshBuilder.MAT_MATTE, 0.88f)
                        roadVerts.quad(
                            pQ(8.8f, lakeDropQ), pQ(145f, lakeDropQ),
                            pP(145f, lakeDropP), pP(8.8f, lakeDropP),
                            0xFF1E374B.toInt(), PbrMeshBuilder.MAT_WATER, 0.08f,
                            uvA = floatArrayOf(0.45f, sVal * 0.05f), uvB = floatArrayOf(7.25f, sVal * 0.05f),
                            uvC = floatArrayOf(7.25f, (sVal + 2f) * 0.05f), uvD = floatArrayOf(0.45f, (sVal + 2f) * 0.05f),
                        )
                    } else {
                        fun waterTaperAt(sSample: Int): Float {
                            if (trackId == EmberEngine.BREAKWATER_TRACK_ID && sSample in 526..546) {
                                return ((sSample - 526) / 20f).coerceIn(0f, 1f)
                            }
                            for (stepBack in 2..24 step 2) {
                                val sb = sSample - stepBack
                                val secBack = EmberEngine.sectorAt(track, sb.toDouble())
                                val lakeBack = when {
                                    trackId == EmberEngine.BREAKWATER_TRACK_ID && sb in -40..540 -> 1
                                    trackId == 0 && sb < 620 -> 1
                                    else -> secBack.lakeDir
                                }
                                if (secBack.isBridge || lakeBack == dir) {
                                    return (stepBack / 24f).coerceIn(0.08f, 1f)
                                }
                            }
                            return 1f
                        }
                        val slopeScaleQ = waterTaperAt(sVal)
                        val slopeScaleP = waterTaperAt(sVal + 2)
                        val b0 = (3.4 + 1.3 * sin(sVal / 17.0) + 0.6 * cos(sVal / 11.0)).toFloat() * slopeScaleQ
                        val b1 = (3.4 + 1.3 * sin((sVal + 2) / 17.0) + 0.6 * cos((sVal + 2) / 11.0)).toFloat() * slopeScaleP
                        val grassCol = when {
                            trackId == 2 -> if (even) 0xFF313945.toInt() else 0xFF282F3B.toInt()
                            trackId == 1 -> if (even) 0xFF3A4429.toInt() else 0xFF303A22.toInt()
                            else -> if (even) 0xFF364528.toInt() else 0xFF2D3B21.toInt() // Natural moss & cedar forest floor
                        }
                        // Verge grass embankment + upper rocky woodland slope with smooth end-taper at bridge entrance (s=284..298m)
                        val hasRetainingWall = dir == -1 && (trackId == EmberEngine.BREAKWATER_TRACK_ID || trackId == 0) && sVal in 20..298
                        val wallTopY = if (hasRetainingWall) {
                            if (sVal >= 284) 1.92f * ((298 - sVal) / 14f).coerceIn(0f, 1f) else 1.92f
                        } else 0f
                        val wallTopNext = if (dir == -1 && (trackId == EmberEngine.BREAKWATER_TRACK_ID || trackId == 0) && (sVal + 2) in 20..298) {
                            if (sVal + 2 >= 284) 1.92f * ((298 - (sVal + 2)) / 14f).coerceIn(0f, 1f) else 1.92f
                        } else 0f
                        val startBankQ = if (hasRetainingWall) -6.52f else df * 6.7f
                        val startBankP = if (wallTopNext > 0.02f) -6.52f else df * 6.7f
                        roadVerts.quad(pQ(startBankQ, wallTopY), pQ(df * 16.5f, b0 + wallTopY * 0.6f), pP(df * 16.5f, b1 + wallTopNext * 0.6f), pP(startBankP, wallTopNext), grassCol, PbrMeshBuilder.MAT_MATTE, 0.88f)
                        val deepSlopeCol = if (trackId == 2) 0xFF1F2633.toInt() else 0xFF23301C.toInt()
                        roadVerts.quad(pQ(df * 16.5f, b0 + wallTopY * 0.6f), pQ(df * 46f, b0 + 9.5f * slopeScaleQ), pP(df * 46f, b1 + 9.5f * slopeScaleP), pP(df * 16.5f, b1 + wallTopNext * 0.6f), deepSlopeCol, PbrMeshBuilder.MAT_MATTE, 0.90f)
                        if (hasRetainingWall && sVal == 296) {
                            // Solid sloped wingwall cap closing hillside verge cleanly onto bridge abutment
                            roadVerts.quad(pQ(-6.34f, wallTopY), pQ(-16.5f, b0 + wallTopY * 0.6f), pP(-16.5f, 0.1f), pP(-6.34f, 0f), 0xFF474E3E.toInt(), PbrMeshBuilder.MAT_MATTE, 0.90f)
                        }
                    }
                } else if (bridge) {
                    val deckSideCol = if (sec.isTimberViaduct) 0xFF5D4029.toInt() else 0xFF50545C.toInt()
                    roadVerts.quad(pQ(df * 6.6f, 0f), pQ(df * 8.1f, -0.7f), pP(df * 8.1f, -0.7f), pP(df * 6.6f, 0f), deckSideCol, PbrMeshBuilder.MAT_MATTE, 0.78f)
                    if (sVal >= 0 && (sVal % 36 == 0)) {
                        val pierPt = pQ(df * 6.95f, 0f)
                        roadVerts.addBox(pierPt[0] - 0.55f, pierPt[0] + 0.55f, pierPt[1] - 3.2f, pierPt[1] - 0.1f, pierPt[2] - 0.65f, pierPt[2] + 0.65f, 0xFF474A50.toInt(), PbrMeshBuilder.MAT_MATTE, 0.84f)
                    }
                } else if (trackId == 2) {
                    roadVerts.quad(pQ(df * 6.65f, 0f), pQ(df * 9.5f, -3.5f), pP(df * 9.5f, -3.5f), pP(df * 6.65f, 0f), 0xFF273040.toInt(), PbrMeshBuilder.MAT_MATTE, 0.88f)
                    roadVerts.quad(pQ(df * 9.5f, -3.5f), pQ(df * 48f, -12.0f), pP(df * 48f, -12.0f), pP(df * 9.5f, -3.5f), 0xFF172030.toInt(), PbrMeshBuilder.MAT_MATTE, 0.90f)
                    if (sVal % 10 == 0 && detHash(sVal * 31 + dir) > 0.35f) {
                        val ltOff = df * (18f + detHash(sVal * 73) * 24f)
                        val lPt = pQ(ltOff, -8.5f)
                        roadVerts.addBox(lPt[0] - 0.35f, lPt[0] + 0.35f, lPt[1], lPt[1] + 0.45f, lPt[2] - 0.35f, lPt[2] + 0.35f, 0xFFFFD06F.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
                    }
                } else {
                    // Open shoreline verge + steel-blue Lake Asahi water + continuous far settlement & forested ridges (every 2m step: zero zebra gaps!)
                    if (trackId == EmberEngine.FOUNDRY_TRACK_ID) {
                        // Harbour concrete quay dropwall with steel edge fenders
                        roadVerts.quad(pQ(df * 6.50f, 0.14f), pQ(df * 7.85f, 0.14f), pP(df * 7.85f, 0.14f), pP(df * 6.50f, 0.14f), if (even) 0xFF5D6268.toInt() else 0xFF53585E.toInt(), PbrMeshBuilder.MAT_MATTE, 0.84f)
                        roadVerts.quad(pQ(df * 7.85f, 0.14f), pQ(df * 8.15f, -1.75f), pP(df * 8.15f, -1.75f), pP(df * 7.85f, 0.14f), 0xFF393E45.toInt(), PbrMeshBuilder.MAT_MATTE, 0.86f)
                        if (sVal % 12 == 0) {
                            val bPt = pQ(df * 7.25f, 0.14f)
                            roadVerts.addBox(bPt[0] - 0.16f, bPt[0] + 0.16f, bPt[1], bPt[1] + 0.44f, bPt[2] - 0.16f, bPt[2] + 0.16f, 0xFFD08328.toInt(), PbrMeshBuilder.MAT_METAL, 0.42f)
                        }
                    } else {
                        roadVerts.quad(pQ(df * 6.65f, 0f), pQ(df * 9.2f, -1.75f), pP(df * 9.2f, -1.75f), pP(df * 6.65f, 0f), 0xFF565955.toInt(), PbrMeshBuilder.MAT_MATTE, 0.88f)
                        if (sVal % 4 == 0) {
                            val rx = df * (7.2f + detHash(sVal * 43) * 1.4f)
                            val rPt = pQ(rx, -1.35f)
                            roadVerts.addBox(rPt[0] - 0.45f, rPt[0] + 0.45f, rPt[1] - 0.4f, rPt[1] + 0.25f, rPt[2] - 0.4f, rPt[2] + 0.4f, 0xFF585E60.toInt(), PbrMeshBuilder.MAT_MATTE, 0.88f)
                        }
                    }
                    // True level lake water plane anchored safely below road elevation (tighter span on curves prevents folding/floating ribbons)
                    val lakeRelQ = min(-1.75f, -1.75f - q.y.toFloat())
                    val lakeRelP = min(-1.75f, -1.75f - p.y.toFloat())
                    val curveTightQ = (abs(q.k).toFloat() / 0.008f).coerceIn(0f, 1f)
                    val curveTightP = (abs(p.k).toFloat() / 0.008f).coerceIn(0f, 1f)
                    val lakeOuterQ = if (q.k > 0.0012) 115f else (245f - 70f * curveTightQ)
                    val lakeOuterP = if (p.k > 0.0012) 115f else (245f - 70f * curveTightP)
                    roadVerts.quad(
                        pQ(df * 9.0f, lakeRelQ), pQ(df * lakeOuterQ, lakeRelQ),
                        pP(df * lakeOuterP, lakeRelP), pP(df * 9.0f, lakeRelP),
                        0xFF1E374B.toInt(), PbrMeshBuilder.MAT_WATER, 0.08f,
                        uvA = floatArrayOf(df * 0.45f, sVal * 0.05f), uvB = floatArrayOf(df * (lakeOuterQ * 0.05f), sVal * 0.05f),
                        uvC = floatArrayOf(df * (lakeOuterP * 0.05f), (sVal + 2f) * 0.05f), uvD = floatArrayOf(df * 0.45f, (sVal + 2f) * 0.05f),
                    )

                    // Opposite forested shore + misty ridge ONLY on straight / left-hand outer side (q.k <= 0.0012) so right bends never fold over the lake/tunnel
                    if (dir == 1 && q.k <= 0.0012 && p.k <= 0.0012) {
                        val shoreStartQ = lakeOuterQ - 18f
                        val shoreStartP = lakeOuterP - 18f
                        val shoreTopQ = shoreStartQ + 56f
                        val shoreTopP = shoreStartP + 56f
                        val ridgeEndQ = shoreTopQ + 98f
                        val ridgeEndP = shoreTopP + 98f
                        val hShore = 6.2f + 2.2f * sin(sVal / 26.0).toFloat()
                        val hShoreN = 6.2f + 2.2f * sin((sVal + 2) / 26.0).toFloat()
                        roadVerts.quad(
                            pQ(shoreStartQ, lakeRelQ - 1.0f), pQ(shoreTopQ, lakeRelQ + hShore),
                            pP(shoreTopP, lakeRelP + hShoreN), pP(shoreStartP, lakeRelP - 1.0f),
                            0xFF233835.toInt(), PbrMeshBuilder.MAT_MATTE, 0.91f,
                        )
                        val ridgeH = 26f + 8f * sin(sVal / 48.0).toFloat()
                        val ridgeN = 26f + 8f * sin((sVal + 2) / 48.0).toFloat()
                        roadVerts.quad(
                            pQ(shoreTopQ, lakeRelQ + hShore - 0.5f), pQ(ridgeEndQ, lakeRelQ + ridgeH),
                            pP(ridgeEndP, lakeRelP + ridgeN), pP(shoreTopP, lakeRelP + hShoreN - 0.5f),
                            0xFF45596B.toInt(), PbrMeshBuilder.MAT_MATTE, 0.93f,
                        )

                        if (sVal in 60..420 && sVal % 24 == 0 && detHash(sVal * 19) > 0.35f) {
                            val hx = shoreStartQ + 4f + detHash(sVal * 59) * 14f
                            val hp = pQ(hx, lakeRelQ + 1.2f)
                            roadVerts.addBox(hp[0] - 1.7f, hp[0] + 1.7f, hp[1], hp[1] + 2.3f, hp[2] - 2.0f, hp[2] + 2.0f, 0xFFD9D5CC.toInt(), PbrMeshBuilder.MAT_MATTE, 0.85f)
                            roadVerts.addBox(hp[0] - 1.9f, hp[0] + 1.9f, hp[1] + 2.3f, hp[1] + 3.3f, hp[2] - 2.2f, hp[2] + 2.2f, 0xFF344150.toInt(), PbrMeshBuilder.MAT_MATTE, 0.82f)
                        }
                    }
                }

                // Weathered Stone Retaining Wall + Mossy Coping Cap on Left Side (18..296m) with smooth taper into bridge
                if (dir == -1 && ((trackId == EmberEngine.BREAKWATER_TRACK_ID && sVal in 18..296) || (trackId == 0 && sVal in 30..296))) {
                    val segPos = ((sVal % 4) / 4f)
                    val segNext = segPos + 0.5f
                    val u0 = 0.015f + (segPos * 0.23f)
                    val u1 = 0.015f + (segNext * 0.23f)
                    val wQ = if (sVal >= 284) 1.92f * ((298 - sVal) / 14f).coerceIn(0f, 1f) else 1.92f
                    val wP = if (sVal + 2 >= 284) 1.92f * ((298 - (sVal + 2)) / 14f).coerceIn(0f, 1f) else 1.92f
                    roadVerts.quad(
                        pQ(-6.34f, 0f), pQ(-6.34f, wQ), pP(-6.34f, wP), pP(-6.34f, 0f),
                        0xFFCFCBC2.toInt(), PbrMeshBuilder.MAT_ATLAS, 0.86f,
                        uvA = floatArrayOf(u0, 0.985f), uvB = floatArrayOf(u0, 0.515f),
                        uvC = floatArrayOf(min(0.485f, u1), 0.515f), uvD = floatArrayOf(min(0.485f, u1), 0.985f),
                    )
                    roadVerts.quad(
                        pQ(-6.60f, wQ), pQ(-6.26f, wQ + 0.04f), pP(-6.26f, wP + 0.04f), pP(-6.60f, wP),
                        0xFF56614E.toInt(), PbrMeshBuilder.MAT_MATTE, 0.88f,
                    )
                }

                // Chipped, Slightly Dirty Shoulder Line & Moderate Weathered Curb
                val kerbCol = if (even) 0xFF9F2E22.toInt() else 0xFFD5CEBE.toInt()
                strip(df * 5.62f, df * 5.96f, 0.012f, 0.012f, kerbCol, PbrMeshBuilder.MAT_MATTE, 0.82f)
                // White outer edge paint with natural wear/chips instead of clean vector bar
                if (detHash(sVal * 71 + dir) > 0.14f) {
                    val chipTrim = if (detHash(sVal * 29) > 0.6f) 0.02f else 0f
                    strip(df * (5.34f + chipTrim), df * 5.47f, 0.016f, 0.016f, 0xFFDAD5C8.toInt(), PbrMeshBuilder.MAT_MATTE, 0.78f)
                }
                if (sid < 5 && detHash(sVal * 13 + dir) > 0.10f) {
                    strip(df * 2.74f, df * 2.83f, 0.014f, 0.014f, 0xFFD5CEC0.toInt(), PbrMeshBuilder.MAT_MATTE, 0.78f)
                }

                // Galvanized Steel W-Beam Guardrail (Upper & Lower Corrugated Rib + Dark Valley Channel + H-Posts)
                val xR = df * 6.13f
                val wSteel = if (sec.isTimberViaduct) 0xFF7D5434.toInt() else 0xFF939AA2.toInt()
                val wValley = if (sec.isTimberViaduct) 0xFF3E2918.toInt() else 0xFF3F454E.toInt()
                val railMat = if (sec.isTimberViaduct) PbrMeshBuilder.MAT_MATTE else PbrMeshBuilder.MAT_METAL
                val railRough = if (sec.isTimberViaduct) 0.76f else 0.36f
                // Top flange + mid recessed groove + bottom steel bead facing road
                strip(xR, xR, 0.64f, 0.77f, wSteel, railMat, railRough)
                strip(xR + df * 0.03f, xR + df * 0.03f, 0.54f, 0.64f, wValley, railMat, railRough + 0.08f)
                strip(xR, xR, 0.42f, 0.54f, wSteel, railMat, railRough)

                if (sVal % 4 == 0) {
                    val c = pQ(df * 6.23f, 0f)
                    roadVerts.addBox(c[0] - 0.06f, c[0] + 0.06f, c[1] - 0.08f, c[1] + 0.84f, c[2] - 0.06f, c[2] + 0.06f, 0xFF424750.toInt(), railMat, 0.44f)
                    // Small guardrail post amber/red reflector clip (matte housing + tiny emissive lens)
                    roadVerts.addBox(c[0] - 0.05f, c[0] + 0.05f, c[1] + 0.76f, c[1] + 0.84f, c[2] - 0.05f, c[2] + 0.05f, if (dir > 0) 0xFFE6A432.toInt() else 0xFFD93F24.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.25f)
                }

                // Urban Foundry Quay dockyard cranes, cargo containers & warehouse silhouettes
                if (trackId == EmberEngine.FOUNDRY_TRACK_ID && dir == -1 && sVal >= 0 && sVal <= trackLen) {
                    roadVerts.quad(pQ(-6.45f, 0f), pQ(-16.0f, 0.05f), pP(-16.0f, 0.05f), pP(-6.45f, 0f), if (even) 0xFF42474E.toInt() else 0xFF393E44.toInt(), PbrMeshBuilder.MAT_MATTE, 0.88f)
                    if (sVal % 18 == 0) {
                        val cx = -9.6f - detHash(sVal * 29) * 2.2f
                        val cPt = pQ(cx, 0.05f)
                        val boxCol = when ((sVal / 18) % 3) {
                            0 -> 0xFFB83924.toInt()
                            1 -> 0xFF285F78.toInt()
                            else -> 0xFFC78A2C.toInt()
                        }
                        roadVerts.addBox(cPt[0] - 1.35f, cPt[0] + 1.35f, cPt[1], cPt[1] + 2.65f, cPt[2] - 3.1f, cPt[2] + 3.1f, boxCol, PbrMeshBuilder.MAT_METAL, 0.62f)
                        if (sVal % 36 == 0) {
                            val stackCol = 0xFF3A4B5C.toInt()
                            roadVerts.addBox(cPt[0] - 1.30f, cPt[0] + 1.30f, cPt[1] + 2.65f, cPt[1] + 5.20f, cPt[2] - 3.0f, cPt[2] + 3.0f, stackCol, PbrMeshBuilder.MAT_METAL, 0.62f)
                        }
                    }
                    if (sVal % 54 == 0) {
                        val whPt = pQ(-14.2f, 0.05f)
                        roadVerts.addBox(whPt[0] - 2.8f, whPt[0] + 2.8f, whPt[1], whPt[1] + 7.2f, whPt[2] - 8.5f, whPt[2] + 8.5f, 0xFF272F3A.toInt(), PbrMeshBuilder.MAT_MATTE, 0.86f)
                        val winCol = if (isNight) 0xFFFFCA68.toInt() else 0xFF6B7B8C.toInt()
                        val winMat = if (isNight) PbrMeshBuilder.MAT_EMISSIVE else PbrMeshBuilder.MAT_GLASS
                        roadVerts.addBox(whPt[0] + 2.75f, whPt[0] + 2.86f, whPt[1] + 4.1f, whPt[1] + 5.1f, whPt[2] - 5.5f, whPt[2] + 5.5f, winCol, winMat, 0.25f)
                    }
                    if (sVal % 96 == 0) {
                        // Grounded twin-leg harbour gantry crane spanning cargo apron (-11.5m) to quay pier (+7.4m)
                        val leftLeg = pQ(-11.5f, 0.05f)
                        val rightLeg = pQ(7.4f, 0.05f)
                        roadVerts.addBox(leftLeg[0] - 0.38f, leftLeg[0] + 0.38f, leftLeg[1], leftLeg[1] + 13.8f, leftLeg[2] - 0.38f, leftLeg[2] + 0.38f, 0xFFD96424.toInt(), PbrMeshBuilder.MAT_METAL, 0.44f)
                        roadVerts.addBox(rightLeg[0] - 0.32f, rightLeg[0] + 0.32f, rightLeg[1], rightLeg[1] + 13.8f, rightLeg[2] - 0.32f, rightLeg[2] + 0.32f, 0xFFD96424.toInt(), PbrMeshBuilder.MAT_METAL, 0.44f)
                        roadVerts.quad(pQ(-12.2f, 13.6f), pQ(8.0f, 13.6f), pP(8.0f, 13.6f), pP(-12.2f, 13.6f), 0xFFD96424.toInt(), PbrMeshBuilder.MAT_METAL, 0.44f)
                        roadVerts.quad(pQ(-12.2f, 13.6f), pQ(8.0f, 13.6f), pQ(8.0f, 14.5f), pQ(-12.2f, 14.5f), 0xFFE67732.toInt(), PbrMeshBuilder.MAT_METAL, 0.44f)
                        roadVerts.quad(pP(-12.2f, 13.6f), pP(-12.2f, 14.5f), pP(8.0f, 14.5f), pP(8.0f, 13.6f), 0xFFB54D18.toInt(), PbrMeshBuilder.MAT_METAL, 0.44f)
                    }
                }

                // Scenic Viewpoint Turnout Bay along Right Shoulder
                if (dir == 1) {
                    val vpHere = EmberM3Systems.scenicViewpoints.firstOrNull { it.trackId == trackId && sVal in (it.s.toInt() - 18)..(it.s.toInt() + 18) }
                    if (vpHere != null) {
                        strip(4.5f, 8.2f, 0.02f, 0.02f, if (even) 0xFF3E6852.toInt() else 0xFFD9C074.toInt(), PbrMeshBuilder.MAT_MATTE, 0.78f)
                        if (abs(sVal - vpHere.s.toInt()) <= 1) {
                            val signPt = pQ(8.0f, 0f)
                            roadVerts.addBox(signPt[0] - 0.12f, signPt[0] + 0.12f, signPt[1], signPt[1] + 2.4f, signPt[2] - 0.12f, signPt[2] + 0.12f, 0xFF473728.toInt(), PbrMeshBuilder.MAT_MATTE, 0.85f)
                            roadVerts.addBox(signPt[0] - 0.95f, signPt[0] + 0.95f, signPt[1] + 2.2f, signPt[1] + 2.95f, signPt[2] - 0.15f, signPt[2] + 0.15f, 0xFF285F4B.toInt(), PbrMeshBuilder.MAT_MATTE, 0.75f)
                        }
                    }
                }

                // Skyline Stunt Bowl closed proving-ground concrete apron & kicker aerial launch arches
                if (trackId == EmberEngine.STUNT_TRACK_ID && sVal >= 0 && sVal <= trackLen) {
                    val apronCol = if (even) 0xFF33434E.toInt() else 0xFF2B3942.toInt()
                    roadVerts.quad(pQ(df * 6.45f, 0f), pQ(df * 14.5f, 0.04f), pP(df * 14.5f, 0.04f), pP(df * 6.45f, 0f), apronCol, PbrMeshBuilder.MAT_MATTE, 0.86f)
                    if (dir == -1 && (sVal == 260 || sVal == 640 || sVal == 1060 || sVal == 1430)) {
                        val lP = pQ(-6.45f, 0f)
                        val rP = pQ(6.45f, 0f)
                        roadVerts.addBox(lP[0] - 0.25f, lP[0] + 0.25f, lP[1], lP[1] + 9.2f, lP[2] - 0.25f, lP[2] + 0.25f, 0xFF1F6E7A.toInt(), PbrMeshBuilder.MAT_METAL, 0.40f)
                        roadVerts.addBox(rP[0] - 0.25f, rP[0] + 0.25f, rP[1], rP[1] + 9.2f, rP[2] - 0.25f, rP[2] + 0.25f, 0xFF1F6E7A.toInt(), PbrMeshBuilder.MAT_METAL, 0.40f)
                        roadVerts.quad(pQ(-6.7f, 8.6f), pQ(6.7f, 8.6f), pQ(6.7f, 9.4f), pQ(-6.7f, 9.4f), 0xFFE6A432.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.25f)
                    }
                }

                // 3D Clustered Cedars + Sparse Yellow Maples + Left-Turn Chevron Signs + Overhanging Sunlight Breakup Boughs
                val treeSide = !bridge && !inTunnel && lakeDir != dir && trackId != EmberEngine.FOUNDRY_TRACK_ID && trackId != EmberEngine.STUNT_TRACK_ID
                val isOpeningBend = (trackId == EmberEngine.BREAKWATER_TRACK_ID || trackId == 0) && sVal in -30..310
                val treeStep = if (isOpeningBend || trackId == 1) (sVal % 4 == 0) else (sVal % 6 == 0)
                if (sVal < trackLen + 140) {
                    if (treeSide && treeStep) {
                        val hA = detHash(sVal * 151 + dir * 77)
                        val hB = detHash(1837 * sVal + dir * 22)
                        val hC = detHash(sVal * 313 + dir * 91)
                        val isYellowMaple = (isOpeningBend || trackId == 1) && hC > 0.82f // Sparse yellow maples (~18%) among cedars!
                        val nearDist = 8.0f + hA * 6.5f
                        val wallTop = if (dir == -1 && (trackId == EmberEngine.BREAKWATER_TRACK_ID || trackId == 0) && sVal in 18..296) 1.65f else 0f
                        val slopeH = wallTop + ((nearDist - 6.5f) / 10f * 2.2f)
                        val treeHeight = (if (isYellowMaple) 7.5f else 9.5f) + hB * 7.0f
                        val basePt = pQ(df * nearDist, slopeH - 0.25f)
                        val trunkCol = if (isYellowMaple) 0xFF3E3127.toInt() else 0xFF2B211A.toInt()
                        // Grounded 3D Bark Trunk + Crossed Botanical Foliage Cards (non-billboard real 3D silhouette!)
                        val trW = 0.22f + hB * 0.14f
                        roadVerts.addBox(basePt[0] - trW, basePt[0] + trW, basePt[1], basePt[1] + treeHeight * 0.56f, basePt[2] - trW, basePt[2] + trW, trunkCol, PbrMeshBuilder.MAT_MATTE, 0.90f)

                        val atlasX = if (isYellowMaple) 1 else 0
                        val treeYaw = q.a.toFloat() + (hC - 0.5f) * 1.3f
                        val crownW = treeHeight * (if (isYellowMaple) 0.48f else 0.38f)
                        for (cardAngle in floatArrayOf(0f, (PI * 0.5).toFloat())) {
                            addCutoutTreeCard(
                                foliageVerts,
                                cx = basePt[0], cy = basePt[1] + 1.1f, cz = basePt[2],
                                yaw = treeYaw + cardAngle,
                                halfWidth = crownW, height = treeHeight * 0.90f,
                                atlasX = atlasX, atlasY = 0,
                            )
                        }

                        // Deeper Background Forest Cluster & Simplified Far Ridge Trees
                        if (hB > 0.35f) {
                            val deepDist = 17.5f + hC * 12.0f
                            val deepPt = pQ(df * deepDist, wallTop + 3.4f)
                            val deepH = 11.0f + hA * 6.5f
                            addCutoutTreeCard(
                                foliageVerts,
                                cx = deepPt[0], cy = deepPt[1], cz = deepPt[2],
                                yaw = q.a.toFloat() + hA,
                                halfWidth = deepH * 0.36f, height = deepH,
                                atlasX = if (hA > 0.86f) 1 else 0, atlasY = 0,
                            )
                        }

                        // Overhanging left cedar branches breaking sunlight over shoulder & asphalt
                        if (isOpeningBend && dir == -1 && sVal in 10..280 && hA > 0.42f) {
                            val boughPt = pQ(-4.9f, 5.2f + hB * 1.6f)
                            addCutoutTreeCard(
                                foliageVerts,
                                cx = boughPt[0], cy = boughPt[1], cz = boughPt[2],
                                yaw = q.a.toFloat() + 0.4f,
                                halfWidth = 2.6f, height = 2.2f,
                                atlasX = 0, atlasY = 0,
                            )
                        }
                    }

                    // Left-Turn Warning Chevron Posts Mounted Around 115..295m Curve
                    if (sVal >= 0 && sVal <= trackLen && sVal % 16 == 0 && abs(q.k) > 0.0038 && sign(q.k).toInt() == -dir) {
                        val signPt = pQ(df * 6.38f, 0f)
                        roadVerts.addBox(signPt[0] - 0.05f, signPt[0] + 0.05f, signPt[1], signPt[1] + 1.55f, signPt[2] - 0.05f, signPt[2] + 0.05f, 0xFF3A3E46.toInt(), PbrMeshBuilder.MAT_METAL, 0.44f)
                        val facePt = pQ(df * 6.38f, 1.15f)
                        addChevronSignQuad(
                            foliageVerts,
                            cx = facePt[0], cy = facePt[1], cz = facePt[2],
                            yaw = q.a.toFloat(),
                            halfWidth = 0.48f, height = 0.72f,
                            flipRight = q.k > 0,
                        )
                    }
                }
            }

            // ------------------------------------------------------------------
            // 2. MATTE PBR ASPHALT + IRREGULAR TAR PATCHES + EDGE DRAINAGE MOISTURE MASK
            // ------------------------------------------------------------------
            // Encode drainage dampness cleanly in vertex color alpha / water mask, and dark repair patches at non-repeating distances!
            val inIrregularPatch = (sVal in 36..46) || (sVal in 88..96) || (sVal in 140..149) || (sVal in 196..209) || (sVal in 258..267) || ((sVal % 137) in 0..8)
            val asphaltBase = when {
                sec.dappledForest && trackId == 1 -> 0xFFB8B6B0.toInt()
                bridge && sec.isTimberViaduct -> 0xFFB09B88.toInt()
                inIrregularPatch -> 0xFFB0B3B8.toInt() // Slightly fresher dark tar patch tint over mipmapped asphalt albedo
                else -> 0xFFFFFFFF.toInt()
            }
            val patchRough = if (inIrregularPatch) 0.70f else 0.84f

            // Shallow localized gutter moisture strips along curved edge drainage pockets instead of continuous strips
            val hasDrainPoolL = (isBreakwaterView || trackId == 0) && ((sVal in 60..145) || (sVal in 175..260))
            val hasDrainPoolR = (isBreakwaterView || trackId == 0) && (sVal in 95..185)
            strip(-5.60f, -4.45f, 0.004f, 0.004f, if (hasDrainPoolL) 0xFFECF1F7.toInt() else asphaltBase, PbrMeshBuilder.MAT_ASPHALT, roughness = if (hasDrainPoolL) 0.52f else patchRough, uScale = 0.30f, vScale = 0.30f)
            strip(-4.45f, 4.45f, 0.004f, 0.004f, asphaltBase, PbrMeshBuilder.MAT_ASPHALT, roughness = patchRough, uScale = 0.30f, vScale = 0.30f)
            strip(4.45f, 5.60f, 0.004f, 0.004f, if (hasDrainPoolR) 0xFFECF1F7.toInt() else asphaltBase, PbrMeshBuilder.MAT_ASPHALT, roughness = if (hasDrainPoolR) 0.55f else patchRough, uScale = 0.30f, vScale = 0.30f)

            // Shoulder gravel/dirt verges outside white edge line
            strip(-6.50f, -5.60f, -0.01f, 0.004f, 0xFF474845.toInt(), PbrMeshBuilder.MAT_MATTE, 0.90f)
            strip(5.60f, 6.50f, 0.004f, -0.01f, 0xFF474845.toInt(), PbrMeshBuilder.MAT_MATTE, 0.90f)

            if (bridge && sVal >= 0 && (sVal % 28 == 0)) {
                strip(-5.60f, 5.60f, 0.016f, 0.016f, 0xFF1D2026.toInt(), PbrMeshBuilder.MAT_METAL, 0.45f)
            }

            // Slightly Chipped Matte Double-Amber Center Line
            if (detHash(sVal * 37) > 0.12f) {
                strip(-0.16f, -0.045f, 0.015f, 0.015f, 0xFFC88F36.toInt(), PbrMeshBuilder.MAT_MATTE, 0.78f)
            }
            if (detHash(sVal * 53 + 7) > 0.14f) {
                strip(0.045f, 0.16f, 0.015f, 0.015f, 0xFFC88F36.toInt(), PbrMeshBuilder.MAT_MATTE, 0.78f)
            }

            // Rock Tunnel Vault (if present) with grounded outer concrete casing & portal frame
            if (inTunnel) {
                val wallCol = if (even) 0xFF282B33.toInt() else 0xFF22252C.toInt()
                val outerWallCol = if (even) 0xFF3E434B.toInt() else 0xFF363B43.toInt()
                val roofCol = if (even) 0xFF1A1D24.toInt() else 0xFF1F2229.toInt()
                val lakeDropQ = min(-1.85f, -1.85f - q.y.toFloat())
                val lakeDropP = min(-1.85f, -1.85f - p.y.toFloat())
                strip(-6.5f, -6.5f, 0f, 5.2f, wallCol, PbrMeshBuilder.MAT_MATTE, 0.90f)
                strip(6.5f, 6.5f, 5.2f, 0f, wallCol, PbrMeshBuilder.MAT_MATTE, 0.90f)
                roadVerts.quad(pQ(-6.5f, 5.2f), pQ(6.5f, 5.2f), pP(6.5f, 5.2f), pP(-6.5f, 5.2f), roofCol, PbrMeshBuilder.MAT_MATTE, 0.90f)
                // Exterior rock-shelter concrete face extending to water level on Lake Asahi tunnel
                if (trackId == 0) {
                    roadVerts.quad(pQ(6.85f, 5.5f), pQ(6.85f, lakeDropQ), pP(6.85f, lakeDropP), pP(6.85f, 5.5f), outerWallCol, PbrMeshBuilder.MAT_MATTE, 0.88f)
                    roadVerts.quad(pQ(-6.85f, 5.5f), pQ(6.85f, 5.5f), pP(6.85f, 5.5f), pP(-6.85f, 5.5f), outerWallCol, PbrMeshBuilder.MAT_MATTE, 0.88f)
                    if (sVal == 620 || sVal == 828) {
                        roadVerts.quad(pQ(-6.95f, 5.6f), pQ(6.95f, 5.6f), pQ(6.95f, 5.15f), pQ(-6.95f, 5.15f), 0xFF4C515A.toInt(), PbrMeshBuilder.MAT_MATTE, 0.86f)
                        roadVerts.quad(pQ(6.48f, 5.6f), pQ(6.95f, 5.6f), pQ(6.95f, lakeDropQ), pQ(6.48f, lakeDropQ), 0xFF4C515A.toInt(), PbrMeshBuilder.MAT_MATTE, 0.86f)
                    }
                }
                if (sVal % 16 == 0) {
                    val lamp = pQ(0f, 4.95f)
                    roadVerts.addBox(lamp[0] - 0.55f, lamp[0] + 0.55f, lamp[1] - 0.08f, lamp[1] + 0.08f, lamp[2] - 0.14f, lamp[2] + 0.14f, 0xFFFFBA4B.toInt(), PbrMeshBuilder.MAT_EMISSIVE, 0.2f)
                }
            }

            // Track Features (Boost pads, Ramps, Wet Slicks, Gravel, Barriers, Pit Lanes, Collectibles, Shortcuts)
            for (feat in trackFeatures) {
                val featStart = feat.s
                val featEnd = feat.s + feat.length
                val xL = (feat.x - feat.halfW).toFloat()
                val xR = (feat.x + feat.halfW).toFloat()
                if (feat.kind == EmberFeatureKind.JUMP_RAMP && sVal >= featStart - 34.0 && sVal < featStart) {
                    val phase = ((sVal - (featStart - 34)).toInt() % 8)
                    if (phase < 4) {
                        val chevCol = if (phase < 2) 0xFFE59D34.toInt() else 0xFFE3DDD0.toInt()
                        val mid = (xL + xR) * 0.5f
                        strip(xL + 0.15f, mid - 0.12f, 0.022f, 0.022f, chevCol, PbrMeshBuilder.MAT_MATTE, 0.78f)
                        strip(mid + 0.12f, xR - 0.15f, 0.022f, 0.022f, chevCol, PbrMeshBuilder.MAT_MATTE, 0.78f)
                    }
                    continue
                }
                if (sVal + 2.0 < featStart || sVal > featEnd) continue
                when (feat.kind) {
                    EmberFeatureKind.BOOST_PAD -> {
                        val padGlow = if (even) 0xFFE07A18.toInt() else 0xFFCC3816.toInt()
                        strip(xL, xR, 0.024f, 0.024f, padGlow, PbrMeshBuilder.MAT_EMISSIVE, 0.30f)
                    }
                    EmberFeatureKind.WET_SLICK -> {
                        strip(xL, xR, 0.020f, 0.020f, 0xFF1A3A4E.toInt(), PbrMeshBuilder.MAT_WATER, 0.10f)
                    }
                    EmberFeatureKind.GRAVEL_SLIDE -> {
                        strip(xL, xR, 0.020f, 0.020f, if (even) 0xFF7D6143.toInt() else 0xFF6B5339.toInt(), PbrMeshBuilder.MAT_MATTE, 0.92f)
                    }
                    EmberFeatureKind.CHICANE_BARRIER -> {
                        if (abs(sVal - featStart) <= 1.2) {
                            val bCenter = pQ(feat.x.toFloat(), 0f)
                            val hw = feat.halfW.toFloat()
                            roadVerts.addBox(bCenter[0] - hw, bCenter[0] + hw, bCenter[1], bCenter[1] + 0.92f, bCenter[2] - 0.9f, bCenter[2] + 0.9f, 0xFFC02D18.toInt(), PbrMeshBuilder.MAT_MATTE, 0.70f)
                            roadVerts.addBox(bCenter[0] - hw * 0.72f, bCenter[0] + hw * 0.72f, bCenter[1] + 0.35f, bCenter[1] + 0.68f, bCenter[2] - 0.93f, bCenter[2] + 0.93f, 0xFFE5DFCE.toInt(), PbrMeshBuilder.MAT_MATTE, 0.70f)
                        }
                    }
                    EmberFeatureKind.JUMP_RAMP -> {
                        val lipH = if (trackId == EmberEngine.BREAKWATER_TRACK_ID || feat.length >= 16.0) 1.22f else 1.15f
                        val h0 = ((sVal - featStart) / feat.length).toFloat().coerceIn(0f, 1f) * lipH
                        val h1 = ((sVal + 2.0 - featStart) / feat.length).toFloat().coerceIn(0f, 1f) * lipH
                        val isLip = (sVal + 2.5 >= featEnd)
                        val deckCol = when {
                            isLip -> 0xFFEEE8D8.toInt()
                            even -> 0xFFC0341A.toInt()
                            else -> 0xFFD9942C.toInt()
                        }
                        // Continuous sloped wedge surface from pQ(h0) -> pP(h1) with solid steel side skirts
                        roadVerts.quad(pQ(xL, h0 + 0.01f), pQ(xR, h0 + 0.01f), pP(xR, h1 + 0.01f), pP(xL, h1 + 0.01f), deckCol, PbrMeshBuilder.MAT_METAL, 0.42f)
                        roadVerts.quad(pQ(xL - 0.12f, 0f), pQ(xL, h0), pP(xL, h1), pP(xL - 0.12f, 0f), 0xFF282D36.toInt(), PbrMeshBuilder.MAT_METAL, 0.46f)
                        roadVerts.quad(pQ(xR, h0), pQ(xR + 0.12f, 0f), pP(xR + 0.12f, 0f), pP(xR, h1), 0xFF282D36.toInt(), PbrMeshBuilder.MAT_METAL, 0.46f)
                    }
                    EmberFeatureKind.PIT_LANE -> {
                        strip(xL, xR, 0.022f, 0.022f, if (even) 0xFF22754D.toInt() else 0xFFE5E0D2.toInt(), PbrMeshBuilder.MAT_MATTE, 0.76f)
                    }
                    EmberFeatureKind.COLLECTIBLE -> {
                        if (abs(sVal - featStart) <= 1.2) {
                            val cPos = pQ(feat.x.toFloat(), 0.75f)
                            roadVerts.addBox(cPos[0] - 0.34f, cPos[0] + 0.34f, cPos[1] - 0.34f, cPos[1] + 0.34f, cPos[2] - 0.34f, cPos[2] + 0.34f, 0xFFE8BE32.toInt(), PbrMeshBuilder.MAT_METAL, 0.25f)
                        }
                    }
                    EmberFeatureKind.SHORTCUT_ENTRY -> {
                        strip(xL, xR, 0.021f, 0.021f, if (even) 0xFF9E6E3C.toInt() else 0xFFD9A23D.toInt(), PbrMeshBuilder.MAT_MATTE, 0.88f)
                    }
                }
            }

            // Start / Checkered Line & Steel Timing Gantry
            if (sVal == 0 || sVal == trackLen) {
                for (a in -11..10) {
                    val x0 = a * 0.48f
                    strip(x0, x0 + 0.48f, 0.022f, 0.022f, if ((a and 1) == 0) 0xFFE0DAC8.toInt() else 0xFF1D2128.toInt(), PbrMeshBuilder.MAT_MATTE, 0.78f)
                }
            }

            // Streetlamp poles & Trackside Workshop Bay (Night/Rain compatibility preserved!)
            if (sVal >= 0 && sVal <= trackLen) {
                for (lt in trackLights) {
                    if (lt.kind == EmberLightKind.STREET_AMBER && abs(sVal - lt.s) <= 1.0) {
                        val sDir = sign(lt.x).toFloat()
                        val poleBase = pQ(sDir * 6.32f, 0f)
                        val tipPt = pQ(sDir * 4.55f, 5.75f)
                        roadVerts.addBox(poleBase[0] - 0.09f, poleBase[0] + 0.09f, poleBase[1], poleBase[1] + 5.85f, poleBase[2] - 0.09f, poleBase[2] + 0.09f, 0xFF282D35.toInt(), PbrMeshBuilder.MAT_METAL, 0.40f)
                        roadVerts.quad(
                            pQ(sDir * 6.32f, 5.75f), pQ(sDir * 4.55f, 5.65f), pQ(sDir * 4.55f, 5.85f), pQ(sDir * 6.32f, 5.95f),
                            0xFF343A44.toInt(), PbrMeshBuilder.MAT_METAL, 0.40f,
                        )
                        val lumCol = if (isNight) 0xFFFFC152.toInt() else 0xFFB0AAA0.toInt()
                        val lumMat = if (isNight) PbrMeshBuilder.MAT_EMISSIVE else PbrMeshBuilder.MAT_METAL
                        roadVerts.addBox(tipPt[0] - 0.24f, tipPt[0] + 0.24f, tipPt[1] - 0.14f, tipPt[1] + 0.08f, tipPt[2] - 0.20f, tipPt[2] + 0.20f, lumCol, lumMat, 0.3f)
                    } else if (isNight && lt.kind == EmberLightKind.WORKSHOP_COOL && sVal in 236..258) {
                        val wDir = sign(lt.x).toFloat()
                        val shopApronX0 = wDir * 6.45f
                        val shopApronX1 = wDir * 11.4f
                        strip(shopApronX0, shopApronX1, 0.04f, 0.04f, if (even) 0xFF666E78.toInt() else 0xFF5A626C.toInt(), PbrMeshBuilder.MAT_MATTE, 0.80f)
                        roadVerts.quad(pQ(wDir * 6.6f, 3.35f), pQ(wDir * 11.4f, 3.55f), pP(wDir * 11.4f, 3.55f), pP(wDir * 6.6f, 3.35f), 0xFF232B36.toInt(), PbrMeshBuilder.MAT_MATTE, 0.78f)
                        val ledCol = if (isNight) 0xFFE8F5FF.toInt() else 0xFFBFC7D0.toInt()
                        val ledMat = if (isNight) PbrMeshBuilder.MAT_EMISSIVE else PbrMeshBuilder.MAT_MATTE
                        roadVerts.quad(pQ(wDir * 7.2f, 3.28f), pQ(wDir * 10.6f, 3.42f), pP(wDir * 10.6f, 3.42f), pP(wDir * 7.2f, 3.28f), ledCol, ledMat, 0.3f)
                        roadVerts.quad(pQ(wDir * 11.4f, 0f), pQ(wDir * 11.4f, 3.55f), pP(wDir * 11.4f, 3.55f), pP(wDir * 11.4f, 0f), 0xFF323E4D.toInt(), PbrMeshBuilder.MAT_MATTE, 0.80f)
                        if (sVal == 236 || sVal == 246 || sVal == 258) {
                            val colPt = pQ(wDir * 6.85f, 0f)
                            roadVerts.addBox(colPt[0] - 0.14f, colPt[0] + 0.14f, colPt[1], colPt[1] + 3.40f, colPt[2] - 0.14f, colPt[2] + 0.14f, 0xFF475769.toInt(), PbrMeshBuilder.MAT_METAL, 0.42f)
                        }
                    }
                }
            }

            if (sVal >= 0 && sVal <= trackLen && (sVal % 540 == 0 || sVal == trackLen)) {
                val archCol = 0xFF1F242B.toInt()
                val trimCol = 0xFFC2301B.toInt()
                val lPost = pQ(-6.45f, 0f)
                val rPost = pQ(6.45f, 0f)
                roadVerts.addBox(lPost[0] - 0.22f, lPost[0] + 0.22f, lPost[1], lPost[1] + 6.4f, lPost[2] - 0.22f, lPost[2] + 0.22f, archCol, PbrMeshBuilder.MAT_METAL, 0.42f)
                roadVerts.addBox(rPost[0] - 0.22f, rPost[0] + 0.22f, rPost[1], rPost[1] + 6.4f, rPost[2] - 0.22f, rPost[2] + 0.22f, archCol, PbrMeshBuilder.MAT_METAL, 0.42f)
                roadVerts.quad(pQ(-6.6f, 5.15f), pQ(6.6f, 5.15f), pQ(6.6f, 6.42f), pQ(-6.6f, 6.42f), archCol, PbrMeshBuilder.MAT_METAL, 0.44f)
                roadVerts.quad(pQ(-6.6f, 6.26f), pQ(6.6f, 6.26f), pQ(6.6f, 6.45f), pQ(-6.6f, 6.45f), trimCol, PbrMeshBuilder.MAT_PAINT, 0.24f)
            }

            // Distant Snow-Capped Volcanic Summit seated naturally on the Lake Asahi horizon (visible across 120 -> 171 -> 265m below sky clouds!)
            if (sVal == 232 && (trackId == EmberEngine.BREAKWATER_TRACK_ID || trackId == 0)) {
                val baseRef = road[(232 + trackNodeOffset).coerceIn(0, road.lastIndex)]
                val sa = sin(baseRef.a); val ca = cos(baseRef.a)
                val vcX = (baseRef.x + ca * 330.0 + sa * 240.0).toFloat()
                val vcZ = -(baseRef.z - sa * 330.0 + ca * 240.0).toFloat()
                val vcY = (baseRef.y - 12.0).toFloat()
                val segs = 16
                val baseR = 165f
                val midR = 58f
                val topR = 17f
                val midH = 52f
                val topH = 74f
                for (i in 0 until segs) {
                    val a0 = (2.0 * PI * i / segs).toFloat()
                    val a1 = (2.0 * PI * (i + 1) / segs).toFloat()
                    val c0 = cos(a0); val s0 = sin(a0)
                    val c1 = cos(a1); val s1 = sin(a1)
                    // Irregular snowline height per radial sector for organic volcanic ridges & snow gullies
                    val snowJitter0 = (midH + 5f * sin(i * 1.9).toFloat())
                    val snowJitter1 = (midH + 5f * sin((i + 1) * 1.9).toFloat())
                    roadVerts.quad(
                        floatArrayOf(vcX + c0 * baseR, vcY, vcZ + s0 * baseR),
                        floatArrayOf(vcX + c1 * baseR, vcY, vcZ + s1 * baseR),
                        floatArrayOf(vcX + c1 * midR, vcY + snowJitter1, vcZ + s1 * midR),
                        floatArrayOf(vcX + c0 * midR, vcY + snowJitter0, vcZ + s0 * midR),
                        0xFF435364.toInt(), PbrMeshBuilder.MAT_MATTE, 0.92f,
                    )
                    roadVerts.quad(
                        floatArrayOf(vcX + c0 * midR, vcY + snowJitter0, vcZ + s0 * midR),
                        floatArrayOf(vcX + c1 * midR, vcY + snowJitter1, vcZ + s1 * midR),
                        floatArrayOf(vcX + c1 * topR, vcY + topH, vcZ + s1 * topR),
                        floatArrayOf(vcX + c0 * topR, vcY + topH, vcZ + s0 * topR),
                        0xFFD8E0EC.toInt(), PbrMeshBuilder.MAT_MATTE, 0.72f,
                    )
                }
            }

            roadStartByNode[idx0] = vStartRoad
            roadCountByNode[idx0] = roadVerts.vertexCount - vStartRoad
            foliageStartByNode[idx0] = vStartFol
            foliageCountByNode[idx0] = foliageVerts.vertexCount - vStartFol

            roadStartByNode[idx0 + 1] = roadStartByNode[idx0]
            roadCountByNode[idx0 + 1] = roadCountByNode[idx0]
            foliageStartByNode[idx0 + 1] = foliageStartByNode[idx0]
            foliageCountByNode[idx0 + 1] = foliageCountByNode[idx0]

            sVal += 2
        }

        return BuiltTrackGeometry(
            roadBuilder = roadVerts,
            roadStartByNode = roadStartByNode,
            roadCountByNode = roadCountByNode,
            foliageBuilder = foliageVerts,
            foliageStartByNode = foliageStartByNode,
            foliageCountByNode = foliageCountByNode,
            trackNodeOffset = trackNodeOffset,
            trackNodeCount = trackNodeCount,
        )
    }

    private fun addCutoutTreeCard(
        mb: EmberTexturedMeshBuilder,
        cx: Float, cy: Float, cz: Float,
        yaw: Float, halfWidth: Float, height: Float,
        atlasX: Int, atlasY: Int,
    ) {
        val rx = cos(yaw) * halfWidth
        val rz = sin(yaw) * halfWidth
        val u0 = atlasX * 0.50f + 0.008f
        val u1 = (atlasX + 1) * 0.50f - 0.008f
        val v0 = atlasY * 0.50f + 0.008f
        val v1 = (atlasY + 1) * 0.50f - 0.008f
        mb.quad(
            cx - rx, cy + height, cz - rz, u0, v0,
            cx + rx, cy + height, cz + rz, u1, v0,
            cx + rx, cy, cz + rz, u1, v1,
            cx - rx, cy, cz - rz, u0, v1,
        )
    }

    private fun addChevronSignQuad(
        mb: EmberTexturedMeshBuilder,
        cx: Float, cy: Float, cz: Float,
        yaw: Float, halfWidth: Float, height: Float,
        flipRight: Boolean,
    ) {
        val rx = cos(yaw) * halfWidth
        val rz = sin(yaw) * halfWidth
        val uLeft = 0.515f
        val uRight = 0.985f
        val u0 = if (flipRight) uRight else uLeft
        val u1 = if (flipRight) uLeft else uRight
        val v0 = 0.515f
        val v1 = 0.985f
        mb.quad(
            cx - rx, cy + height, cz - rz, u0, v0,
            cx + rx, cy + height, cz + rz, u1, v0,
            cx + rx, cy, cz + rz, u1, v1,
            cx - rx, cy, cz - rz, u0, v1,
        )
    }

    private fun detHash(n: Int): Float {
        var a = n * 0x5bd1e995
        a = a xor (a ushr 17)
        val u = (a * 0x27d4eb2d).toLong() and 0xFFFFFFFFL
        return u / 4294967296f
    }
}

class EmberTexturedMeshBuilder(initialFloats: Int = 160_000) {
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
        java.nio.ByteBuffer.allocateDirect(count * 4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(buf, 0, count)
            position(0)
        }
}
