package com.duelarena.app.iron

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.duelarena.core.IronAttackKind
import com.duelarena.core.IronEvent
import com.duelarena.core.IronEventKind
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Original percussive procedural sound synthesizer matching `iron/foley.js` plus optional haptics.
 * Pre-generates 24 kHz static PCM buffers once on initialization — zero GC churn during combat.
 */
class IronFoleyEngine(context: Context) {
    private val appContext = context.applicationContext
    private val sampleRate = 24_000
    private val voicesPerClip = 2

    private class ClipPool(val tracks: List<AudioTrack>) {
        var cursor = 0
        fun play() {
            if (tracks.isEmpty()) return
            val tr = tracks[cursor]
            cursor = (cursor + 1) % tracks.size
            runCatching {
                if (tr.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    tr.stop()
                }
                tr.reloadStaticData()
                tr.play()
            }
        }
        fun stopAll() {
            tracks.forEach { tr -> runCatching { if (tr.playState == AudioTrack.PLAYSTATE_PLAYING) tr.stop() } }
        }
        fun release() {
            tracks.forEach { tr -> runCatching { tr.release() } }
        }
    }

    private val clips = HashMap<String, ClipPool>(10)
    @Volatile var isReady = false
        private set

    private val vibrator: Vibrator? = run {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun prepareAsync(onReady: () -> Unit = {}) {
        if (isReady) {
            onReady()
            return
        }
        thread(name = "iron-foley-init", isDaemon = true) {
            val specs = listOf(
                "jab" to floatArrayOf(0.24f, 0.68f, 69f, 133f, 1.02f, 610f, 0.29f),
                "heavy" to floatArrayOf(0.38f, 1.04f, 48f, 130f, 1.30f, 413f, 0.41f),
                "burst" to floatArrayOf(0.69f, 1.20f, 39f, 161f, 1.44f, 388f, 0.36f),
                "wind" to floatArrayOf(0.17f, 0.00f, 0f, 0f, 0.56f, 0f, 0.00f),
                "parry" to floatArrayOf(0.49f, 0.30f, 92f, 137f, 0.90f, 1225f, 0.73f),
                "guard" to floatArrayOf(0.32f, 0.27f, 89f, 119f, 0.68f, 775f, 0.51f),
                "break" to floatArrayOf(0.46f, 0.91f, 57f, 167f, 1.65f, 636f, 0.52f),
                "bell" to floatArrayOf(1.08f, 0.29f, 58f, 144f, 0.43f, 754f, 0.73f),
                "go" to floatArrayOf(0.43f, 0.60f, 58f, 177f, 0.27f, 442f, 0.46f),
            )
            synchronized(clips) {
                if (!isReady) {
                    val harmonics = doubleArrayOf(1.0, 1.62, 2.191, 3.56)
                    for ((label, v) in specs) {
                        val pcm = synthesizeClip(v, harmonics)
                        val pool = ArrayList<AudioTrack>(voicesPerClip)
                        repeat(voicesPerClip) {
                            buildStaticTrack(pcm)?.let { pool.add(it) }
                        }
                        clips[label] = ClipPool(pool)
                    }
                    isReady = true
                }
            }
            onReady()
        }
    }

    private fun synthesizeClip(v: FloatArray, harmonics: DoubleArray): ShortArray {
        val seconds = v[0].toDouble()
        val body = v[1].toDouble()
        val punch = v[2].toDouble()
        val fall = v[3].toDouble()
        val hiss = v[4].toDouble()
        val ring = v[5].toDouble()
        val metal = v[6].toDouble()

        val len = (sampleRate * seconds).toInt().coerceAtLeast(1)
        val out = ShortArray(len)
        var seed = 22_900L
        var low = 0.0
        var slower = 0.0
        var phase = 0.0

        for (i in 0 until len) {
            seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL
            val noise = seed.toDouble() / 2147483648.0 - 1.0
            val t = i.toDouble() / sampleRate
            val q = t / seconds
            low += 0.43 * (noise - low)
            slower += 0.08 * (low - slower)
            phase += PI * 2.0 * (punch + fall * exp(-t * 65.0)) / sampleRate
            val thump = sin(phase) * body * exp(-q * 9.0)
            val scrape = hiss * (low - slower) * exp(-t * (if (body != 0.0) 38.0 else 16.0)) * 0.95
            var rim = 0.0
            if (metal > 0.0) {
                for (h in harmonics) {
                    rim += sin(t * 2.0 * PI * h * ring) * metal * exp(-q * 5.0 * h) * 0.34
                }
            }
            val tail = slower * 0.56 * exp(-q * 5.0) * (body + 0.21)
            val sample = tanh((thump + scrape + rim + tail) * 1.27) * 0.68 *
                min(1.0, t * 1200.0) * min(1.0, (1.0 - q) * 20.0)
            out[i] = (sample * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun buildStaticTrack(pcm: ShortArray): AudioTrack? = runCatching {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val bytes = pcm.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(bytes)
            .build()
        track.write(pcm, 0, pcm.size)
        track
    }.getOrNull()

    fun emitForEvent(e: IronEvent, soundEnabled: Boolean, hapticsEnabled: Boolean) {
        if (soundEnabled && e.kind != IronEventKind.EMPTY) {
            val clipKey = when (e.kind) {
                IronEventKind.HIT -> e.attackKind?.wireName ?: "jab"
                IronEventKind.BRACE -> "guard"
                IronEventKind.WIND -> "wind"
                IronEventKind.PARRY -> "parry"
                IronEventKind.GUARD -> "guard"
                IronEventKind.BREAK -> "break"
                IronEventKind.BELL -> "bell"
                IronEventKind.GO -> "go"
                IronEventKind.EMPTY -> null
            }
            if (clipKey != null) {
                synchronized(clips) {
                    clips[clipKey]?.play()
                }
            }
        }

        if (hapticsEnabled) {
            when (e.kind) {
                IronEventKind.HIT -> {
                    val heavy = e.big || e.hard || e.attackKind == IronAttackKind.BURST || e.attackKind == IronAttackKind.HEAVY
                    pulse(if (heavy) 32L else 16L, if (heavy) 210 else 125)
                }
                IronEventKind.BREAK -> pulse(42L, 235)
                IronEventKind.PARRY -> pulse(28L, 220)
                IronEventKind.GUARD, IronEventKind.BRACE -> pulse(12L, 95)
                IronEventKind.BELL -> pulse(36L, 180)
                else -> Unit
            }
        }
    }

    private fun pulse(ms: Long, amp: Int) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(ms, amp.coerceIn(1, 255)))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(ms)
            }
        }
    }

    fun stopAll() {
        synchronized(clips) {
            clips.values.forEach { it.stopAll() }
        }
    }

    fun release() {
        synchronized(clips) {
            clips.values.forEach { it.release() }
            clips.clear()
            isReady = false
        }
    }
}
