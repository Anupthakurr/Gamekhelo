package com.duelarena.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sign

enum class EmberPaceSeverity(val gradeLabel: String, val badgeColorHex: Long) {
    HAIRPIN("HAIRPIN", 0xFFD93F24),
    HARD_1("1 TIGHT", 0xFFED421F),
    TIGHT_2("2 SHARP", 0xFFFF6D2E),
    MEDIUM_3("3 MED", 0xFFFFB43B),
    FAST_4("4 FAST", 0xFFFFD06F),
    QUICK_5("5 EASY", 0xFF9CE8FF),
    FLAT_6("6 FLAT", 0xFF66D19E),
    CREST("CREST", 0xFFEBC294),
    JUMP("JUMP", 0xFFFFD06F),
    HAZARD("HAZARD", 0xFFFF9471),
}

enum class EmberPaceLead(val leadSec: Double, val label: String) {
    EARLY(3.0, "Early"),
    NORMAL(2.1, "Normal"),
    LATE(1.3, "Late"),
}

data class EmberPaceCall(
    val id: Int,
    val triggerS: Double,
    val endS: Double,
    val turnRight: Boolean,
    val severity: EmberPaceSeverity,
    val callText: String,
    val spokenText: String,
    val extraCue: String? = null,
    val isHazard: Boolean = false,
)

/**
 * Curvature, elevation crest, and surface hazard pace-note generator for Ember Pass rally stages.
 */
object EmberPaceNotes {
    fun generateForTrack(
        t: EmberTrack,
        weather: EmberWeather,
        features: List<EmberRoadFeature>,
        road: List<RoadNode>? = null,
    ): List<EmberPaceCall> {
        val out = mutableListOf<EmberPaceCall>()
        val len = t.len.coerceAtLeast(300)
        var s = 48
        var idCounter = 1

        while (s < len - 60) {
            var maxK = 0.0
            var domSign = 0.0
            var peakS = s.toDouble()
            for (kProbe in s..(s + 42).coerceAtMost(len - 30) step 4) {
                val bendVal = EmberEngine.bend(t, kProbe.toDouble())
                val aK = abs(bendVal)
                if (aK > maxK) {
                    maxK = aK
                    domSign = sign(bendVal)
                    peakS = kProbe.toDouble()
                }
            }

            if (maxK >= 0.0022) {
                val sev = when {
                    maxK >= 0.0110 -> EmberPaceSeverity.HAIRPIN
                    maxK >= 0.0090 -> EmberPaceSeverity.HARD_1
                    maxK >= 0.0072 -> EmberPaceSeverity.TIGHT_2
                    maxK >= 0.0054 -> EmberPaceSeverity.MEDIUM_3
                    maxK >= 0.0040 -> EmberPaceSeverity.FAST_4
                    maxK >= 0.0030 -> EmberPaceSeverity.QUICK_5
                    else -> EmberPaceSeverity.FLAT_6
                }
                val right = domSign > 0.0
                val dirWord = if (right) "RIGHT" else "LEFT"
                val dirShort = if (right) "R" else "L"
                val nextK = abs(EmberEngine.bend(t, peakS + 32.0))
                val tightens = nextK > maxK * 1.15 && maxK >= 0.0040
                val crestSoon = abs(EmberEngine.height(t, peakS) - (EmberEngine.height(t, peakS - 18.0) + EmberEngine.height(t, peakS + 18.0)) * 0.5) > 0.55
                val sec = EmberEngine.sectorAt(t, peakS)
                val extra = buildList {
                    if (tightens) add("TIGHTENS")
                    if (crestSoon) add("OVER CREST")
                    if (sec.isBridge) add("BRIDGE")
                    if (sec.inTunnel) add("TUNNEL")
                    if (weather == EmberWeather.RAIN || sec.dappledForest) add("CAUTION WET")
                }.firstOrNull()

                val callText = buildString {
                    append(if (sev == EmberPaceSeverity.HAIRPIN) "HAIRPIN $dirShort" else "$dirShort${sev.gradeLabel.substringBefore(' ')}")
                    if (extra != null) append(" · $extra")
                }
                val spoken = buildString {
                    append(if (sev == EmberPaceSeverity.HAIRPIN) "Hairpin $dirWord" else "$dirWord ${sev.gradeLabel.substringBefore(' ').lowercase()}")
                    if (extra != null) append(", ${extra.lowercase()}")
                }
                out += EmberPaceCall(
                    id = idCounter++,
                    triggerS = s.toDouble(),
                    endS = peakS + 30.0,
                    turnRight = right,
                    severity = sev,
                    callText = callText,
                    spokenText = spoken,
                    extraCue = extra,
                    isHazard = tightens || sev == EmberPaceSeverity.HAIRPIN || sev == EmberPaceSeverity.HARD_1,
                )
                s += 78
                continue
            }

            // Check elevation crest or bridge when bend is mild
            val yMid = EmberEngine.height(t, s.toDouble())
            val yPrev = EmberEngine.height(t, (s - 18).toDouble())
            val yNext = EmberEngine.height(t, (s + 18).toDouble())
            if (yMid - (yPrev + yNext) * 0.5 > 0.65) {
                out += EmberPaceCall(
                    id = idCounter++,
                    triggerS = s.toDouble(),
                    endS = s + 40.0,
                    turnRight = false,
                    severity = EmberPaceSeverity.CREST,
                    callText = "CREST · KEEP CENTER",
                    spokenText = "Crest, keep center",
                    extraCue = "BLIND CREST",
                )
                s += 68
                continue
            }

            s += 32
        }

        // Inject feature callouts (jumps, wet slicks, gravel) sorted in route order
        for (f in features) {
            if (f.kind == EmberFeatureKind.JUMP_RAMP) {
                val lane = if (f.x < -0.5) "KEEP LEFT" else if (f.x > 0.5) "KEEP RIGHT" else "CENTER"
                out += EmberPaceCall(
                    id = idCounter++,
                    triggerS = max(12.0, f.s - 25.0),
                    endS = f.s + f.length,
                    turnRight = f.x > 0,
                    severity = EmberPaceSeverity.JUMP,
                    callText = "JUMP · $lane",
                    spokenText = "Jump, ${lane.lowercase()}",
                    extraCue = lane,
                )
            } else if (f.kind == EmberFeatureKind.GRAVEL_SLIDE || f.kind == EmberFeatureKind.WET_SLICK) {
                val lbl = if (f.kind == EmberFeatureKind.GRAVEL_SLIDE) "GRAVEL CUT" else "WET SLICK"
                out += EmberPaceCall(
                    id = idCounter++,
                    triggerS = max(12.0, f.s - 15.0),
                    endS = f.s + f.length,
                    turnRight = f.x > 0,
                    severity = EmberPaceSeverity.HAZARD,
                    callText = "CAUTION · $lbl",
                    spokenText = "Caution, ${lbl.lowercase()}",
                    extraCue = lbl,
                    isHazard = true,
                )
            }
        }
        return out.sortedBy { it.triggerS }
    }

    fun activeCallAt(
        calls: List<EmberPaceCall>,
        s: Double,
        speedMs: Double,
        leadSec: Double,
    ): EmberPaceCall? {
        if (calls.isEmpty()) return null
        val lookDist = (speedMs.coerceAtLeast(10.0) * leadSec).coerceIn(22.0, 130.0)
        return calls.firstOrNull { call ->
            s >= (call.triggerS - lookDist) && s <= call.endS
        }
    }
}
