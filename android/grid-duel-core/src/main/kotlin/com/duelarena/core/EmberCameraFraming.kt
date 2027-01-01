package com.duelarena.core

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.tan

data class EmberChaseFramingSpec(
    val distanceBehindM: Float,
    val heightAboveRoadM: Float,
    val horizontalFovDeg: Float,
    val verticalFovDeg: Float,
    val pitchDownDeg: Float,
)

data class EmberChaseProjectionMetrics(
    val carRearAxleWidthFrac: Float,
    val rearTyreYFromTopFrac: Float,
    val horizonYFromTopFrac: Float,
)

/**
 * Computes calibrated perspective framing for close and wide chase views so a 16:9 viewport
 * places the car near ~28-32% width, rear tyre contact near ~78% height, and horizon near ~40%.
 */
object EmberCameraFraming {
    fun closeChase(
        aspect: Float,
        widePreset: Boolean,
        boostSurge: Float,
        fovBiasDeg: Float = 0f,
        heightBiasM: Float = 0f,
        distBiasM: Float = 0f,
    ): EmberChaseFramingSpec {
        val safeAspect = max(0.35f, aspect)
        val portrait = safeAspect < 1.15f
        val rawHfov = when {
            widePreset -> 72.0f + boostSurge * 2.5f
            portrait -> 46.0f + boostSurge * 2.0f
            else -> 64.0f + boostSurge * 3.0f
        }
        val hfovDeg = (rawHfov + fovBiasDeg).coerceIn(38f, 92f)
        val halfH = tan((hfovDeg * 0.5f) * (PI / 180.0))
        val vfovDeg = (2.0 * atan(halfH / safeAspect) * (180.0 / PI)).toFloat().coerceIn(30f, 68f)
        val distM = (when {
            widePreset -> 8.40f
            portrait -> 6.80f
            else -> 6.65f
        } + distBiasM).coerceIn(4.4f, 11.2f)
        val heightM = (when {
            widePreset -> 2.05f
            portrait -> 1.85f
            else -> 1.42f
        } + heightBiasM).coerceIn(0.95f, 3.2f)
        val pitchDownDeg = when {
            widePreset -> 4.20f
            portrait -> 5.20f
            else -> 3.85f
        }
        return EmberChaseFramingSpec(
            distanceBehindM = distM,
            heightAboveRoadM = heightM,
            horizontalFovDeg = hfovDeg,
            verticalFovDeg = vfovDeg,
            pitchDownDeg = pitchDownDeg,
        )
    }

    /**
     * Exact closed-form projection check on flat road for verifying car width, rear tyre Y, and horizon Y.
     */
    fun projectMetricsOnFlatRoad(
        spec: EmberChaseFramingSpec,
        carWidthM: Float = 2.04f,
        rearAxleOffsetFromCenterM: Float = 1.42f,
    ): EmberChaseProjectionMetrics {
        val degToRad = (PI / 180.0)
        val tanHalfH = tan(spec.horizontalFovDeg * 0.5 * degToRad).toFloat()
        val tanHalfV = tan(spec.verticalFovDeg * 0.5 * degToRad).toFloat()
        val pitchRad = (spec.pitchDownDeg * degToRad).toFloat()

        val horizonNdcY = tan(pitchRad) / max(1e-4f, tanHalfV)
        val horizonTopFrac = 0.5f * (1f - horizonNdcY)

        val dTyre = max(0.5f, spec.distanceBehindM - rearAxleOffsetFromCenterM)
        val tyreWidthFrac = carWidthM / (2f * dTyre * tanHalfH)
        val angleToTyre = atan2(spec.heightAboveRoadM, dTyre)
        val angleBelowAxis = angleToTyre - pitchRad
        val tyreNdcY = -tan(angleBelowAxis) / max(1e-4f, tanHalfV)
        val tyreTopFrac = 0.5f * (1f - tyreNdcY)

        return EmberChaseProjectionMetrics(
            carRearAxleWidthFrac = tyreWidthFrac,
            rearTyreYFromTopFrac = tyreTopFrac,
            horizonYFromTopFrac = horizonTopFrac,
        )
    }
}
