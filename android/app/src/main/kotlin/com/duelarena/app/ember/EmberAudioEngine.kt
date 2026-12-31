package com.duelarena.app.ember

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * Procedural local engine, gear-shift, tyre scrub, and air-rush audio + crisp driving haptics.
 * Produces zero allocations during playback and goes completely silent on mute, pause, or focus loss.
 */
class EmberAudioEngine(context: Context) {
    private val appContext = context.applicationContext
    private val sampleRate = 22050
    private val frameSamples = 512

    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null

    @Volatile private var audible = false
    @Volatile private var targetSpeedMs = 0f
    @Volatile private var targetSlide = 0f
    @Volatile private var targetSurge = 0f
    @Volatile private var targetThrottle = 0f
    @Volatile private var reducedMotion = false

    private val vibrator: Vibrator? = run {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private var hapticsAllowed = true

    fun updateTelemetry(
        activeAndSoundOn: Boolean,
        speedMs: Double,
        slide: Double,
        surge: Double,
        throttle: Double,
        reducedMotionEnabled: Boolean,
        hapticsEnabled: Boolean,
    ) {
        audible = activeAndSoundOn
        targetSpeedMs = speedMs.toFloat().coerceIn(0f, 80f)
        targetSlide = slide.toFloat().coerceIn(0f, 1f)
        targetSurge = surge.toFloat().coerceIn(0f, 1f)
        targetThrottle = throttle.toFloat().coerceIn(0f, 1f)
        reducedMotion = reducedMotionEnabled
        hapticsAllowed = hapticsEnabled
    }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        workerThread = Thread(::audioLoop, "ember-audio").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        audible = false
        running.set(false)
        val t = workerThread
        workerThread = null
        runCatching { t?.join(200) }
    }

    fun triggerCollisionHaptic() {
        pulse(36L, 210)
    }

    fun triggerBoostHaptic() {
        pulse(22L, 165)
    }

    fun triggerBrakeScrubHaptic() {
        if (!reducedMotion) pulse(12L, 85)
    }

    fun triggerFinishHaptic() {
        val vib = vibrator ?: return
        if (!hapticsAllowed) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(longArrayOf(0L, 28L, 45L, 42L), intArrayOf(0, 150, 0, 220), -1))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(45L)
            }
        }
    }

    private fun pulse(durationMs: Long, amplitude: Int) {
        val vib = vibrator ?: return
        if (!hapticsAllowed || !vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amp = if (reducedMotion) min(90, amplitude) else amplitude
                vib.vibrate(VibrationEffect.createOneShot(durationMs, amp.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        }
    }

    private fun audioLoop() {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(frameSamples * 4)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        runCatching { track.play() }.onFailure {
            runCatching { track.release() }
            return
        }

        val buffer = ShortArray(frameSamples)
        var phaseMain = 0.0
        var phaseSub = 0.0
        var lcg = 0x1234567
        var prevNoise = 0f
        var gainSmooth = 0f

        try {
            while (running.get()) {
                val isAudible = audible
                val targetGain = if (isAudible) 1f else 0f
                val spd = targetSpeedMs
                val slide = targetSlide
                val surge = targetSurge
                val throttle = targetThrottle

                // 4-step virtual transmission curve matching `drive.js` gear feel
                val gearFactor = when {
                    spd < 17f -> 1.0f + (spd / 17f) * 0.44f
                    spd < 33f -> 0.86f + ((spd - 17f) / 16f) * 0.56f
                    spd < 49f -> 0.90f + ((spd - 33f) / 16f) * 0.58f
                    else -> 0.94f + ((spd - 49f) / 22f) * 0.65f
                }
                val baseFreq = 44f + spd * 1.48f * gearFactor + surge * 26f
                val overtoneFreq = baseFreq * 1.98f

                for (i in 0 until frameSamples) {
                    gainSmooth += (targetGain - gainSmooth) * 0.015f
                    if (gainSmooth < 0.0005f) {
                        buffer[i] = 0
                        continue
                    }

                    phaseMain += (2.0 * PI * baseFreq) / sampleRate
                    phaseSub += (2.0 * PI * overtoneFreq) / sampleRate
                    if (phaseMain > 2.0 * PI) phaseMain -= 2.0 * PI
                    if (phaseSub > 2.0 * PI) phaseSub -= 2.0 * PI

                    // Warm triangle-ish low-end growl + subtle harmonic bite
                    val tri = (2.0 / PI) * kotlin.math.asin(sin(phaseMain))
                    val harmonic = sin(phaseSub) * (0.35 + 0.35 * throttle)
                    val engineEnv = 0.14f + 0.10f * throttle + 0.14f * surge
                    val engineSample = ((tri + harmonic) * engineEnv).toFloat()

                    // Deterministic LCG noise shaped into tyre screech + air rush
                    lcg = lcg * 1664525 + 1013904223
                    val rawNoise = ((lcg ushr 16) and 0x7FFF) / 16384f - 1f
                    val bandNoise = (rawNoise - prevNoise) * 0.5f
                    prevNoise = rawNoise * 0.72f + prevNoise * 0.28f

                    val windLevel = (spd / 72f) * (0.045f + 0.075f * surge)
                    val tyreLevel = if (reducedMotion) 0f else slide * 0.20f
                    val noiseSample = bandNoise * (windLevel + tyreLevel)

                    val combined = (engineSample + noiseSample) * gainSmooth * 0.42f
                    val clamped = abs(combined).let { a ->
                        if (a > 0.95f) kotlin.math.sign(combined) * 0.95f else combined
                    }
                    buffer[i] = (clamped * 32767f).toInt().toShort()
                }

                track.write(buffer, 0, frameSamples)
            }
        } finally {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.release() }
        }
    }
}
