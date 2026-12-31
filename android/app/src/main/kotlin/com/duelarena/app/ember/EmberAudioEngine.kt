package com.duelarena.app.ember

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * Procedural engine growl + tyre scrub + optional synthwave arcade music track,
 * offline TextToSpeech race commentator, and crisp event haptics.
 */
class EmberAudioEngine(context: Context) {
    private val appContext = context.applicationContext
    private val sampleRate = 22050
    private val frameSamples = 512

    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null

    @Volatile private var audible = false
    @Volatile private var musicOn = true
    @Volatile private var commentatorOn = true
    @Volatile private var targetSpeedMs = 0f
    @Volatile private var targetSlide = 0f
    @Volatile private var targetSurge = 0f
    @Volatile private var targetThrottle = 0f
    @Volatile private var reducedMotion = false

    @Volatile private var ttsReady = false
    @Volatile private var lastCommentMs = 0L
    private var tts: TextToSpeech? = null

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
        musicEnabled: Boolean = musicOn,
        commentatorEnabled: Boolean = commentatorOn,
    ) {
        audible = activeAndSoundOn
        musicOn = musicEnabled
        commentatorOn = commentatorEnabled
        targetSpeedMs = speedMs.toFloat().coerceIn(0f, 82f)
        targetSlide = slide.toFloat().coerceIn(0f, 1f)
        targetSurge = surge.toFloat().coerceIn(0f, 1f)
        targetThrottle = throttle.toFloat().coerceIn(0f, 1f)
        reducedMotion = reducedMotionEnabled
        hapticsAllowed = hapticsEnabled
    }

    fun speakCommentator(line: String) {
        if (!audible || !commentatorOn || line.isBlank()) return
        val now = System.currentTimeMillis()
        if (now - lastCommentMs < 3600L) return
        lastCommentMs = now
        val engine = tts ?: return
        if (!ttsReady) return
        runCatching {
            engine.speak(line, TextToSpeech.QUEUE_FLUSH, null, "ember_${now}")
        }
    }

    fun start() {
        if (tts == null) {
            runCatching {
                tts = TextToSpeech(appContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.language = Locale.US
                        tts?.setSpeechRate(1.12f)
                        ttsReady = true
                    }
                }
            }
        }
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
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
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
        var musicBassPhase = 0.0
        var musicLeadPhase = 0.0
        var sampleCounter = 0L
        var lcg = 0x1234567
        var prevNoise = 0f
        var gainSmooth = 0f

        // Driving D-minor synthwave bassline & arpeggio chord progression (zero assets!)
        val bassNotes = floatArrayOf(73.42f, 73.42f, 87.31f, 98.00f, 65.41f, 65.41f, 82.41f, 87.31f)
        val leadNotes = floatArrayOf(293.66f, 349.23f, 440.00f, 349.23f, 261.63f, 329.63f, 392.00f, 523.25f)

        try {
            while (running.get()) {
                val isAudible = audible
                val targetGain = if (isAudible) 1f else 0f
                val playMusic = isAudible && musicOn
                val spd = targetSpeedMs
                val slide = targetSlide
                val surge = targetSurge
                val throttle = targetThrottle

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
                        sampleCounter++
                        continue
                    }

                    phaseMain += (2.0 * PI * baseFreq) / sampleRate
                    phaseSub += (2.0 * PI * overtoneFreq) / sampleRate
                    if (phaseMain > 2.0 * PI) phaseMain -= 2.0 * PI
                    if (phaseSub > 2.0 * PI) phaseSub -= 2.0 * PI

                    val tri = (2.0 / PI) * kotlin.math.asin(sin(phaseMain))
                    val harmonic = sin(phaseSub) * (0.35 + 0.35 * throttle)
                    val engineEnv = 0.14f + 0.10f * throttle + 0.14f * surge
                    val engineSample = ((tri + harmonic) * engineEnv).toFloat()

                    // Procedural driving BGM synth step (138 BPM 16th note = 2396 samples/step)
                    var musicSample = 0f
                    if (playMusic) {
                        val step = ((sampleCounter / 4792L) % 8).toInt()
                        val subStep = ((sampleCounter / 2396L) % 2).toInt()
                        val bassF = bassNotes[step]
                        val leadF = leadNotes[(step + subStep * 2) % 8]
                        musicBassPhase += (2.0 * PI * bassF) / sampleRate
                        musicLeadPhase += (2.0 * PI * leadF) / sampleRate
                        if (musicBassPhase > 2.0 * PI) musicBassPhase -= 2.0 * PI
                        if (musicLeadPhase > 2.0 * PI) musicLeadPhase -= 2.0 * PI
                        val pulseGate = if ((sampleCounter % 2396L) < 1750L) 1.0f else 0.35f
                        val bass = ((2.0 / PI) * kotlin.math.asin(sin(musicBassPhase))).toFloat() * 0.095f * pulseGate
                        val arp = sin(musicLeadPhase).toFloat() * 0.048f * pulseGate
                        musicSample = bass + arp
                    }

                    lcg = lcg * 1664525 + 1013904223
                    val rawNoise = ((lcg ushr 16) and 0x7FFF) / 16384f - 1f
                    val bandNoise = (rawNoise - prevNoise) * 0.5f
                    prevNoise = rawNoise * 0.72f + prevNoise * 0.28f

                    val windLevel = (spd / 72f) * (0.045f + 0.075f * surge)
                    val tyreLevel = if (reducedMotion) 0f else slide * 0.20f
                    val noiseSample = bandNoise * (windLevel + tyreLevel)

                    val combined = (engineSample + noiseSample + musicSample) * gainSmooth * 0.42f
                    val clamped = abs(combined).let { a ->
                        if (a > 0.95f) kotlin.math.sign(combined) * 0.95f else combined
                    }
                    buffer[i] = (clamped * 32767f).toInt().toShort()
                    sampleCounter++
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
