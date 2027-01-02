package com.duelarena.app.ember

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import com.duelarena.core.EmberAudioMix
import com.duelarena.core.EmberMusicState
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/**
 * Adaptive zero-GC audio synthesizer + 5-channel stem mixer:
 * - Dynamic adaptive BGM responding smoothly to COUNTDOWN, ACCELERATION, DRIFTING, NITRO, FINAL STRETCH & VICTORY
 * - Independent volumes for music, engine, tyres, collisions, and environmental ambience
 * - Smooth crossfade ducking when user's local soundtrack deck plays
 * - Offline TextToSpeech commentator & event haptics
 */
class EmberAudioEngine(context: Context) {
    private val appContext = context.applicationContext
    private val sampleRate = 22050
    private val frameSamples = 512

    private val running = AtomicBoolean(false)
    private var workerThread: Thread? = null

    @Volatile private var audible = false
    @Volatile private var cuesAllowed = false
    @Volatile private var musicAudible = false
    @Volatile private var musicOn = true
    @Volatile private var externalMusicPlaying = false
    @Volatile private var garageMusicPlaying = false
    @Volatile private var commentatorOn = true

    private var soundPool: SoundPool? = null
    private var garagePlayer: MediaPlayer? = null
    private var garagePlayerPrepared = false
    private val cueIds = HashMap<String, Int>()
    private val loadedCueIds = java.util.Collections.synchronizedSet(HashSet<Int>())
    @Volatile private var lastGravelCueMs = 0L
    @Volatile private var lastFlybyCueMs = 0L

    @Volatile private var musicStateTarget = EmberMusicState.IDLE
    @Volatile private var musicTempoBpmTarget = 122f
    @Volatile private var musicIntensityTarget = 0.65f
    @Volatile private var musicHarmonicTarget = 0.30f

    @Volatile private var volMusic = 0.72f
    @Volatile private var volEngine = 0.85f
    @Volatile private var volTyre = 0.80f
    @Volatile private var volCollision = 0.85f
    @Volatile private var volEnvironment = 0.75f

    @Volatile private var targetSpeedMs = 0f
    @Volatile private var targetSlide = 0f
    @Volatile private var targetSurge = 0f
    @Volatile private var targetThrottle = 0f
    @Volatile private var targetRpmNorm = 0.25f
    @Volatile private var targetGear = 1
    @Volatile private var targetInTunnel = false
    @Volatile private var targetOnBridge = false
    @Volatile private var targetRainLevel = 0f
    @Volatile private var targetWaterDepth = 0f
    @Volatile private var reducedMotion = false

    // Discrete synthesized mechanical / collision transient counters (atomic countdown samples)
    @Volatile private var exitClickSamples = 0
    @Volatile private var jointBumpSamples = 0
    @Volatile private var shiftCutSamples = 0
    @Volatile private var liftBurbleSamples = 0
    @Volatile private var landingThumpSamples = 0
    @Volatile private var collisionImpactSamples = 0
    @Volatile private var collisionImpactTotalSamples = 1
    @Volatile private var collisionImpactSeverity = 0.7f
    @Volatile private var collisionIsCarHit = true
    @Volatile private var kerbClickSamples = 0
    @Volatile private var abilitySamples = 0
    @Volatile private var abilityPhase = 0.0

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
        rpmNorm: Float = 0.35f,
        gear: Int = 1,
        inTunnel: Boolean = false,
        onBridge: Boolean = false,
        rainLevel: Float = 0f,
        wheelWaterDepth: Float = 0f,
        musicState: EmberMusicState = EmberMusicState.ACCELERATION,
        musicTempoBpm: Float = 132f,
        musicIntensity: Float = 0.8f,
        musicHarmonicDrive: Float = 0.45f,
        mix: EmberAudioMix = EmberAudioMix(),
        externalLocalMusicActive: Boolean = false,
        musicAudibleOverride: Boolean = activeAndSoundOn,
    ) {
        val m = mix.clamped()
        audible = activeAndSoundOn
        cuesAllowed = activeAndSoundOn || musicAudibleOverride
        musicAudible = musicAudibleOverride
        musicOn = musicEnabled
        externalMusicPlaying = externalLocalMusicActive
        commentatorOn = commentatorEnabled
        updateGarageMusicState(play = musicState == EmberMusicState.IDLE && musicEnabled && musicAudibleOverride && !externalLocalMusicActive, vol = (m.musicVolume * 0.42f).coerceIn(0f, 0.55f))
        volMusic = m.musicVolume
        volEngine = m.engineVolume
        volTyre = m.tyreVolume
        volCollision = m.collisionVolume
        volEnvironment = m.environmentVolume

        musicStateTarget = musicState
        musicTempoBpmTarget = musicTempoBpm.coerceIn(95f, 176f)
        musicIntensityTarget = musicIntensity.coerceIn(0f, 1f)
        musicHarmonicTarget = musicHarmonicDrive.coerceIn(0f, 1f)

        targetSpeedMs = speedMs.toFloat().coerceIn(0f, 82f)
        targetSlide = slide.toFloat().coerceIn(0f, 1f)
        targetSurge = surge.toFloat().coerceIn(0f, 1f)
        targetThrottle = throttle.toFloat().coerceIn(0f, 1f)
        targetRpmNorm = rpmNorm.coerceIn(0.15f, 1f)
        targetGear = gear.coerceIn(1, 5)
        targetInTunnel = inTunnel
        targetOnBridge = onBridge
        targetRainLevel = rainLevel.coerceIn(0f, 1f)
        targetWaterDepth = wheelWaterDepth.coerceIn(0f, 1f)
        reducedMotion = reducedMotionEnabled
        hapticsAllowed = hapticsEnabled
    }

    private fun playCue(name: String, volScale: Float, rate: Float = 1f, allowOutsideActiveDrive: Boolean = false) {
        if (!allowOutsideActiveDrive && !audible) return
        if (allowOutsideActiveDrive && !cuesAllowed) return
        val pool = soundPool ?: return
        val id = cueIds[name] ?: return
        if (!loadedCueIds.contains(id)) return
        val v = volScale.coerceIn(0f, 1f)
        if (v < 0.02f) return
        runCatching { pool.play(id, v, v, 1, 0, rate.coerceIn(0.6f, 1.5f)) }
    }

    private fun updateGarageMusicState(play: Boolean, vol: Float) {
        val mp = garagePlayer ?: run {
            garageMusicPlaying = false
            return
        }
        if (!garagePlayerPrepared) {
            garageMusicPlaying = false
            return
        }
        runCatching {
            if (play && vol > 0.01f) {
                mp.setVolume(vol, vol)
                if (!mp.isPlaying) mp.start()
                garageMusicPlaying = true
            } else {
                if (mp.isPlaying) mp.pause()
                garageMusicPlaying = false
            }
        }.onFailure { garageMusicPlaying = false }
    }

    fun triggerCountdownBeep() {
        playCue("count", 0.70f * volEnvironment, allowOutsideActiveDrive = true)
    }

    fun triggerGoCue() {
        playCue("go", 0.85f * volEnvironment, allowOutsideActiveDrive = true)
    }

    fun triggerCheckpointCue() {
        playCue("checkpoint", 0.65f * volEnvironment)
    }

    fun triggerFlybyCue() {
        val now = System.currentTimeMillis()
        if (now - lastFlybyCueMs < 1400L) return
        lastFlybyCueMs = now
        playCue("flyby", 0.58f * volEnvironment)
    }

    fun triggerGravelScrapeCue() {
        val now = System.currentTimeMillis()
        if (now - lastGravelCueMs < 750L) return
        lastGravelCueMs = now
        playCue("gravel", 0.48f * volTyre)
    }

    fun triggerSelectCue() {
        playCue("select", 0.45f * volEnvironment, allowOutsideActiveDrive = true)
    }

    fun triggerAbilityCue() {
        if (!audible) return
        abilitySamples = (sampleRate * 0.19).toInt()
        playCue("boost_on", 0.55f * volEnvironment, rate = 1.25f)
        if (!reducedMotion) pulse(22L, 185)
    }

    fun triggerExitBoostAward() {
        exitClickSamples = (sampleRate * 0.085).toInt()
        playCue("checkpoint", 0.55f * volEnvironment, rate = 1.18f)
        pulse(18L, 195)
    }

    fun triggerBridgeJoint() {
        jointBumpSamples = (sampleRate * 0.055).toInt()
        if (!reducedMotion) pulse(9L, 70)
    }

    fun triggerGearShift() {
        shiftCutSamples = (sampleRate * 0.042).toInt()
        playCue("upshift", 0.56f * volEngine)
    }

    fun triggerThrottleLift() {
        liftBurbleSamples = (sampleRate * 0.14).toInt()
        playCue("blowoff", 0.44f * volEngine)
    }

    fun triggerKerbHaptic() {
        kerbClickSamples = (sampleRate * 0.040).toInt()
        if (!reducedMotion) pulse(10L, 88)
    }

    fun triggerLandingThump(clean: Boolean) {
        landingThumpSamples = (sampleRate * 0.125).toInt()
        playCue("land", (if (clean) 0.72f else 0.92f) * volCollision, rate = if (clean) 1.0f else 0.88f)
        if (!reducedMotion) pulse(if (clean) 22L else 32L, if (clean) 175 else 230)
    }

    fun triggerBoostHaptic() {
        playCue("boost_on", 0.78f * volEngine)
        pulse(22L, 185)
    }

    fun triggerBrakeScrubHaptic() {
        pulse(14L, 125)
    }

    fun triggerCollisionHaptic(severity: Float = 0.75f, isCarHit: Boolean = true) {
        val sev = severity.coerceIn(0.25f, 1.0f)
        val durSec = if (isCarHit) (0.19f + sev * 0.14f) else (0.14f + sev * 0.08f)
        val total = (sampleRate * durSec).toInt().coerceAtLeast(1)
        collisionImpactSeverity = sev
        collisionIsCarHit = isCarHit
        collisionImpactTotalSamples = total
        collisionImpactSamples = total
        playCue("rail_hit", (0.55f + 0.45f * sev) * volCollision, rate = if (isCarHit) (0.86f + sev * 0.12f) else 1.04f)
        if (!hapticsAllowed) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val peak = if (reducedMotion) (90 + (sev * 35f).toInt()) else (155 + (sev * 100f).toInt()).coerceIn(1, 255)
                if (isCarHit && !reducedMotion && sev >= 0.45f) {
                    val mid = (peak * 0.62f).toInt().coerceIn(1, 255)
                    val timings = longArrayOf(0L, 42L, 26L, (30L + (sev * 34f).toLong()))
                    val amps = intArrayOf(0, peak, 20, mid)
                    vib.vibrate(VibrationEffect.createWaveform(timings, amps, -1))
                } else {
                    vib.vibrate(VibrationEffect.createOneShot((28L + (sev * 28f).toLong()), peak))
                }
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate((34L + (sev * 36f).toLong()))
            }
        }
    }

    fun triggerFinishHaptic() {
        playCue("finish", 0.85f * volEnvironment, allowOutsideActiveDrive = true)
        pulse(42L, 220)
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
        if (soundPool == null) {
            runCatching {
                val pool = SoundPool.Builder()
                    .setMaxStreams(6)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build(),
                    )
                    .build()
                pool.setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) loadedCueIds.add(sampleId)
                }
                val cueNames = arrayOf(
                    "rail_hit", "land", "upshift", "blowoff", "boost_on",
                    "checkpoint", "count", "go", "finish", "flyby", "gravel", "select",
                )
                for (name in cueNames) {
                    runCatching {
                        appContext.assets.openFd("ember/audio/$name.wav").use { afd ->
                            cueIds[name] = pool.load(afd, 1)
                        }
                    }
                }
                soundPool = pool
            }
        }
        if (garagePlayer == null) {
            runCatching {
                val mp = MediaPlayer()
                appContext.assets.openFd("ember/audio/garage.ogg").use { afd ->
                    mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                mp.isLooping = true
                mp.setOnPreparedListener { garagePlayerPrepared = true }
                mp.prepareAsync()
                garagePlayer = mp
            }
        }
        if (tts == null) {
            runCatching {
                tts = TextToSpeech(appContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        runCatching { tts?.setLanguage(Locale.ENGLISH) }
                        ttsReady = true
                    }
                }
            }
        }
        if (running.compareAndSet(false, true)) {
            workerThread = Thread(::audioLoop, "ember-audio").apply {
                isDaemon = true
                priority = Thread.MAX_PRIORITY - 2
                start()
            }
        }
    }

    fun stop() {
        running.set(false)
        audible = false
        cuesAllowed = false
        workerThread?.interrupt()
        workerThread = null
        runCatching { garagePlayer?.stop(); garagePlayer?.release() }
        garagePlayer = null
        garagePlayerPrepared = false
        garageMusicPlaying = false
        runCatching { soundPool?.release() }
        soundPool = null
        cueIds.clear()
        loadedCueIds.clear()
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    private fun pulse(durationMs: Long, amplitude: Int) {
        if (!hapticsAllowed) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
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
        var musicHarmPhase = 0.0
        var drumKickPhase = 0.0
        var beatPhase = 0.0

        var sampleCounter = 0L
        var lcg = 0x1234567
        var prevNoise = 0f
        var sfxGainSmooth = 0f
        var musicGainSmooth = 0f

        // Smooth stem gains
        var sMusicVol = volMusic
        var sEngineVol = volEngine
        var sTyreVol = volTyre
        var sCollisionVol = volCollision
        var sEnvVol = volEnvironment
        var synthDuckSmooth = 1f

        // Smooth musical state blend weights
        var tempoSmooth = 122f
        var intenSmooth = 0.65f
        var harmSmooth = 0.30f
        var wIdle = 1f
        var wCountdown = 0f
        var wAccel = 0f
        var wDrift = 0f
        var wNitro = 0f
        var wFinal = 0f
        var wVictory = 0f

        // State chord progressions (Hz)
        val accelBass = floatArrayOf(73.42f, 73.42f, 87.31f, 98.00f, 65.41f, 65.41f, 82.41f, 98.00f)
        val accelLead = floatArrayOf(293.66f, 349.23f, 440.00f, 349.23f, 261.63f, 329.63f, 392.00f, 523.25f)
        val driftLead = floatArrayOf(311.13f, 349.23f, 466.16f, 392.00f, 293.66f, 349.23f, 440.00f, 587.33f)
        val nitroLead = floatArrayOf(587.33f, 698.46f, 880.00f, 698.46f, 523.25f, 659.25f, 783.99f, 1046.50f)
        val finalLead = floatArrayOf(329.63f, 440.00f, 523.25f, 659.25f, 349.23f, 493.88f, 587.33f, 783.99f)
        val victoryBass = floatArrayOf(87.31f, 98.00f, 110.00f, 146.83f, 87.31f, 98.00f, 130.81f, 146.83f)
        val victoryLead = floatArrayOf(349.23f, 440.00f, 587.33f, 698.46f, 440.00f, 523.25f, 659.25f, 880.00f)

        val tunnelEchoBuf = FloatArray(2600)
        var echoCursor = 0
        var clickPhase = 0.0
        var bridgePhase = 0.0
        var thumpPhase = 0.0
        var impactPhase = 0.0
        var kerbPhase = 0.0
        var tunnelMixSmooth = 0f

        try {
            while (running.get()) {
                val isSfxAudible = audible
                val targetSfxGain = if (isSfxAudible) 1f else 0f
                val playSynthMusic = musicAudible && musicOn
                val targetMusicGain = if (playSynthMusic) 1f else 0f
                val duckTarget = if (externalMusicPlaying || garageMusicPlaying) 0f else 1f

                val spd = targetSpeedMs
                val slide = targetSlide
                val surge = targetSurge
                val throttle = targetThrottle
                val rpm = targetRpmNorm
                val tunnelTarget = if (targetInTunnel) 1f else 0f
                val rainLevel = targetRainLevel
                val waterDepth = targetWaterDepth
                val st = musicStateTarget

                val baseFreq = 46f + rpm * (68f + targetGear * 7f) + spd * 0.48f + surge * 24f
                val overtoneFreq = baseFreq * 1.99f

                val mVolT = if (playSynthMusic) volMusic else 0f
                val eVolT = volEngine
                val tVolT = volTyre
                val cVolT = volCollision
                val envVolT = volEnvironment

                val tIdle = if (st == EmberMusicState.IDLE) 1f else 0f
                val tCount = if (st == EmberMusicState.COUNTDOWN) 1f else 0f
                val tAccel = if (st == EmberMusicState.ACCELERATION) 1f else 0f
                val tDrift = if (st == EmberMusicState.DRIFTING) 1f else 0f
                val tNitro = if (st == EmberMusicState.NITRO) 1f else 0f
                val tFinal = if (st == EmberMusicState.FINAL_STRETCH) 1f else 0f
                val tVictory = if (st == EmberMusicState.VICTORY) 1f else 0f

                for (i in 0 until frameSamples) {
                    sfxGainSmooth += (targetSfxGain - sfxGainSmooth) * 0.015f
                    musicGainSmooth += (targetMusicGain - musicGainSmooth) * 0.012f
                    tunnelMixSmooth += (tunnelTarget - tunnelMixSmooth) * 0.004f
                    synthDuckSmooth += (duckTarget - synthDuckSmooth) * 0.003f

                    sMusicVol += (mVolT - sMusicVol) * 0.01f
                    sEngineVol += (eVolT - sEngineVol) * 0.01f
                    sTyreVol += (tVolT - sTyreVol) * 0.01f
                    sCollisionVol += (cVolT - sCollisionVol) * 0.01f
                    sEnvVol += (envVolT - sEnvVol) * 0.01f

                    tempoSmooth += (musicTempoBpmTarget - tempoSmooth) * 0.0035f
                    intenSmooth += (musicIntensityTarget - intenSmooth) * 0.005f
                    harmSmooth += (musicHarmonicTarget - harmSmooth) * 0.005f

                    wIdle += (tIdle - wIdle) * 0.0025f
                    wCountdown += (tCount - wCountdown) * 0.0035f
                    wAccel += (tAccel - wAccel) * 0.0035f
                    wDrift += (tDrift - wDrift) * 0.0045f
                    wNitro += (tNitro - wNitro) * 0.0055f
                    wFinal += (tFinal - wFinal) * 0.0035f
                    wVictory += (tVictory - wVictory) * 0.0030f

                    if (sfxGainSmooth < 0.0005f && musicGainSmooth < 0.0005f) {
                        buffer[i] = 0
                        sampleCounter++
                        continue
                    }

                    // 1. Engine stem (5-gear harmonic + upshift + lift burble)
                    phaseMain += (2.0 * PI * baseFreq) / sampleRate
                    phaseSub += (2.0 * PI * overtoneFreq) / sampleRate
                    if (phaseMain > 2.0 * PI) phaseMain -= 2.0 * PI
                    if (phaseSub > 2.0 * PI) phaseSub -= 2.0 * PI

                    val tri = (2.0 / PI) * kotlin.math.asin(sin(phaseMain))
                    val harmonic = sin(phaseSub) * (0.32 + 0.40 * throttle + 0.16 * rpm)
                    val shiftDuck = if (shiftCutSamples > 0) {
                        shiftCutSamples--
                        0.42f
                    } else 1.0f
                    val engineEnv = (0.13f + 0.12f * throttle + 0.13f * surge) * shiftDuck
                    val engineBase = ((tri + harmonic) * engineEnv).toFloat()

                    // Noise generator shared across tyres, wind, rain, drum hats, collisions
                    lcg = lcg * 1664525 + 1013904223
                    val rawNoise = ((lcg ushr 16) and 0x7FFF) / 16384f - 1f
                    val bandNoise = (rawNoise - prevNoise) * 0.5f
                    prevNoise = rawNoise * 0.72f + prevNoise * 0.28f

                    val liftBurble = if (liftBurbleSamples > 0) {
                        liftBurbleSamples--
                        val decay = liftBurbleSamples / (sampleRate * 0.14f)
                        (bandNoise * 0.14f * decay * sin(sampleCounter * 0.09).toFloat())
                    } else 0f
                    val engineSample = (engineBase + liftBurble) * sEngineVol

                    // 2. Tyre stem
                    val tyreScrub = if (reducedMotion) 0f else (bandNoise * slide * 0.24f)
                    val tyreSample = tyreScrub * sTyreVol

                    // 3. Collision & road surface impulse stem (multi-layer chassis thump + metal crunch + debris)
                    var collisionFx = 0f
                    if (collisionImpactSamples > 0) {
                        val total = collisionImpactTotalSamples.coerceAtLeast(1).toFloat()
                        val frac = collisionImpactSamples / total
                        val sev = collisionImpactSeverity
                        collisionImpactSamples--
                        val thumpHz = if (collisionIsCarHit) (46.0 + 68.0 * frac * frac) else (58.0 + 44.0 * frac)
                        impactPhase += (2.0 * PI * thumpHz) / sampleRate
                        val subThump = sin(impactPhase).toFloat() * (if (collisionIsCarHit) 0.56f else 0.40f)
                        val bodyCrunch = bandNoise * (if (collisionIsCarHit) 0.44f else 0.30f) * (0.45f + 0.55f * frac)
                        val metalClang = if (collisionIsCarHit) {
                            (sin(impactPhase * 6.35) * 0.22 + sin(impactPhase * 11.7) * 0.11).toFloat() * frac * frac * frac
                        } else {
                            sin(impactPhase * 4.8).toFloat() * 0.10f * frac * frac
                        }
                        collisionFx += (subThump + bodyCrunch + metalClang) * frac * (0.55f + 0.65f * sev)
                    }
                    if (jointBumpSamples > 0) {
                        val frac = jointBumpSamples / (sampleRate * 0.055f)
                        jointBumpSamples--
                        bridgePhase += (2.0 * PI * 86.0) / sampleRate
                        collisionFx += sin(bridgePhase).toFloat() * 0.22f * frac
                    }
                    if (kerbClickSamples > 0) {
                        val frac = kerbClickSamples / (sampleRate * 0.040f)
                        kerbClickSamples--
                        kerbPhase += (2.0 * PI * 145.0) / sampleRate
                        collisionFx += sin(kerbPhase).toFloat() * 0.16f * frac
                    }
                    if (landingThumpSamples > 0) {
                        val frac = landingThumpSamples / (sampleRate * 0.125f)
                        landingThumpSamples--
                        val thumpF = 34.0 + 36.0 * frac
                        thumpPhase += (2.0 * PI * thumpF) / sampleRate
                        collisionFx += sin(thumpPhase).toFloat() * 0.35f * frac * frac
                    }
                    if (abilitySamples > 0) {
                        val frac = abilitySamples / (sampleRate * 0.19f)
                        abilitySamples--
                        val hz = 420.0 + (1.0 - frac) * 580.0
                        abilityPhase += (2.0 * PI * hz) / sampleRate
                        collisionFx += sin(abilityPhase).toFloat() * 0.24f * frac
                    }
                    val collisionSample = collisionFx * sCollisionVol

                    // 4. Environment stem (aero wind, weather rain patter, exit click, tunnel echo)
                    val exitClick = if (exitClickSamples > 0) {
                        val frac = exitClickSamples / (sampleRate * 0.085f)
                        exitClickSamples--
                        clickPhase += (2.0 * PI * 1420.0) / sampleRate
                        sin(clickPhase).toFloat() * 0.28f * frac * frac
                    } else 0f
                    val windLevel = (spd / 70f) * (0.055f + 0.120f * surge)
                    val rainNoise = bandNoise * (rainLevel * 0.075f + waterDepth * (spd / 55f) * 0.19f)
                    val envDry = (bandNoise * windLevel + rainNoise + exitClick) * sEnvVol

                    val acousticFeed = engineSample + collisionSample + envDry
                    val delayed = tunnelEchoBuf[echoCursor]
                    tunnelEchoBuf[echoCursor] = acousticFeed * 0.65f + delayed * 0.34f
                    echoCursor = (echoCursor + 1) % tunnelEchoBuf.size
                    val echoedAcoustics = acousticFeed + delayed * (0.42f * tunnelMixSmooth * sEnvVol)

                    // 5. Dynamic Adaptive Music Synthesizer (crossfaded across all 7 states)
                    var musicSample = 0f
                    val effectiveMusicGain = sMusicVol * synthDuckSmooth * intenSmooth
                    if (effectiveMusicGain > 0.002f) {
                        val beatsPerSec = tempoSmooth / 60.0
                        val sixteenHz = beatsPerSec * 4.0
                        beatPhase += sixteenHz / sampleRate
                        val step16 = beatPhase.toInt()
                        val subFrac = (beatPhase - step16.toDouble()).toFloat()
                        val barStep = (step16 / 2) and 7

                        val bassHz = (accelBass[barStep] * (1f - wVictory) + victoryBass[barStep] * wVictory) *
                            (1f + wCountdown * 0.0f)
                        val arpIdx = (barStep + (step16 and 1) * 2) and 7
                        val leadHz =
                            accelLead[arpIdx] * (wIdle + wCountdown + wAccel) +
                                driftLead[arpIdx] * wDrift +
                                nitroLead[arpIdx] * wNitro +
                                finalLead[arpIdx] * wFinal +
                                victoryLead[arpIdx] * wVictory

                        musicBassPhase += (2.0 * PI * bassHz) / sampleRate
                        musicLeadPhase += (2.0 * PI * leadHz) / sampleRate
                        musicHarmPhase += (2.0 * PI * leadHz * 1.5) / sampleRate
                        if (musicBassPhase > 2.0 * PI) musicBassPhase -= 2.0 * PI
                        if (musicLeadPhase > 2.0 * PI) musicLeadPhase -= 2.0 * PI
                        if (musicHarmPhase > 2.0 * PI) musicHarmPhase -= 2.0 * PI

                        val beatInBar = step16 and 3
                        // Sidechain duck on quarter beat + gate
                        val kickEnv = if (beatInBar == 0 && subFrac < 0.75f) (1f - subFrac / 0.75f) else 0f
                        val sideChain = 1f - kickEnv * 0.35f * (1f - wIdle * 0.7f)
                        val noteGate = if (subFrac < 0.74f) 1f else 0.32f

                        val bassWave = ((2.0 / PI) * kotlin.math.asin(sin(musicBassPhase))).toFloat()
                        val bass = bassWave * 0.11f * sideChain * (1f - wIdle * 0.35f)

                        val leadWave = sin(musicLeadPhase).toFloat()
                        val fifthWave = sin(musicHarmPhase).toFloat()
                        val countdownTick = if (wCountdown > 0.15f && beatInBar == 0 && subFrac < 0.18f) {
                            sin(musicLeadPhase * 2.0).toFloat() * 0.12f * wCountdown
                        } else 0f
                        val leadGain = (0.036f + harmSmooth * 0.045f + wVictory * 0.03f) * (1f - wIdle * 0.5f)
                        val lead = (leadWave + fifthWave * (0.35f * wNitro + 0.25f * wFinal + 0.30f * wVictory)) *
                            leadGain * noteGate

                        // Synthesized drum punch: sub kick on beat + tight hi-hat during Drift / Nitro / Final Stretch
                        var kickSample = 0f
                        if (kickEnv > 0.01f && wIdle < 0.65f) {
                            val kf = 46.0 + 92.0 * kickEnv * kickEnv
                            drumKickPhase += (2.0 * PI * kf) / sampleRate
                            if (drumKickPhase > 2.0 * PI) drumKickPhase -= 2.0 * PI
                            kickSample = sin(drumKickPhase).toFloat() * 0.12f * kickEnv * (0.55f + 0.45f * (wAccel + wNitro + wFinal + wDrift))
                        }
                        val hatActivity = (wDrift * 0.8f + wNitro + wFinal * 1.15f).coerceIn(0f, 1.2f)
                        val hatGate = if ((step16 and 1) == 1 && subFrac < 0.35f) (1f - subFrac / 0.35f) else 0f
                        val hatSample = bandNoise * 0.055f * hatGate * hatActivity

                        musicSample = (bass + lead + countdownTick + kickSample + hatSample) * effectiveMusicGain
                    }

                    val combined = ((echoedAcoustics + tyreSample) * sfxGainSmooth + musicSample * musicGainSmooth) * 0.48f
                    val clamped = if (abs(combined) > 0.95f) sign(combined) * 0.95f else combined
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
