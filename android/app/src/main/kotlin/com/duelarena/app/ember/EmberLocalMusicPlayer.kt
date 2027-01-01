package com.duelarena.app.ember

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.provider.OpenableColumns
import com.duelarena.core.EmberMusicDirector
import com.duelarena.core.EmberMusicState
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Off-thread dual-deck local audio player supporting true equal-power crossfades,
 * seamless near-end transitions, pause fade-outs, and dynamic racing event gain curves.
 * Runs exclusively on a dedicated audio HandlerThread so rendering & 120 Hz physics stay lock-free.
 */
class EmberLocalMusicPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val released = AtomicBoolean(false)

    private val thread = HandlerThread("ember-local-music", Process.THREAD_PRIORITY_AUDIO).apply { start() }
    private val handler = Handler(thread.looper)

    @Volatile
    var isLocalDeckAudible: Boolean = false
        private set

    var onRequestAutoAdvance: (() -> Unit)? = null
    var onTrackLoadError: ((uri: String) -> Unit)? = null

    private var activeDeck: Deck? = null
    private var fadingDeck: Deck? = null
    private var currentUri: String? = null
    private var wantPlaying: Boolean = false
    private var pausedByLifecycle: Boolean = false

    private var targetBaseVolume: Float = 0.72f
    private var targetEventScale: Float = 1.0f
    private var smoothedOutputGain: Float = 0.72f
    private var crossfadeActive: Boolean = false
    private var crossfadeStartMs: Long = 0L
    private var crossfadeDurationMs: Long = 1100L
    private var autoAdvanceDispatchedForUri: String? = null
    private var tickerScheduled: Boolean = false

    private class Deck(
        val uri: String,
        val player: MediaPlayer,
        var prepared: Boolean = false,
        var currentGain: Float = 0f,
    )

    private val tickRunnable = object : Runnable {
        override fun run() {
            tickerScheduled = false
            if (released.get()) return
            onTick()
            if (needTicker()) {
                tickerScheduled = true
                handler.postDelayed(this, 30L)
            }
        }
    }

    fun playTrack(
        uriString: String,
        crossfadeMs: Long = 1100L,
        forceRestart: Boolean = false,
    ) {
        if (released.get() || uriString.isBlank()) return
        handler.post {
            if (released.get()) return@post
            wantPlaying = true
            pausedByLifecycle = false

            val existing = activeDeck
            if (existing != null && existing.uri == uriString && existing.prepared && !forceRestart) {
                runCatching {
                    if (!existing.player.isPlaying) {
                        existing.currentGain = 0f
                        existing.player.setVolume(0f, 0f)
                        existing.player.start()
                        crossfadeStartMs = android.os.SystemClock.uptimeMillis()
                        crossfadeDurationMs = 260L
                        crossfadeActive = true
                    }
                }
                isLocalDeckAudible = true
                scheduleTicker()
                return@post
            }

            // Move current active deck to outgoing crossfade slot
            fadingDeck?.let { releaseDeck(it) }
            fadingDeck = activeDeck?.takeIf { it.prepared }
            if (activeDeck != null && activeDeck !== fadingDeck) {
                releaseDeck(activeDeck!!)
            }
            activeDeck = null
            currentUri = uriString
            autoAdvanceDispatchedForUri = null

            val mp = MediaPlayer()
            val newDeck = Deck(uri = uriString, player = mp)
            activeDeck = newDeck

            runCatching {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                mp.setOnPreparedListener { readyMp ->
                    if (released.get() || activeDeck !== newDeck) {
                        runCatching { readyMp.release() }
                        return@setOnPreparedListener
                    }
                    newDeck.prepared = true
                    newDeck.currentGain = if (fadingDeck != null) 0f else (targetBaseVolume * targetEventScale).coerceIn(0f, 1f)
                    runCatching {
                        readyMp.setVolume(newDeck.currentGain, newDeck.currentGain)
                        if (wantPlaying && !pausedByLifecycle) {
                            readyMp.start()
                            isLocalDeckAudible = true
                        }
                    }
                    if (fadingDeck != null) {
                        crossfadeStartMs = android.os.SystemClock.uptimeMillis()
                        crossfadeDurationMs = crossfadeMs.coerceIn(250L, 2500L)
                        crossfadeActive = true
                    }
                    scheduleTicker()
                }
                mp.setOnCompletionListener { doneMp ->
                    handler.post {
                        if (released.get() || activeDeck?.player !== doneMp) return@post
                        if (autoAdvanceDispatchedForUri != uriString) {
                            autoAdvanceDispatchedForUri = uriString
                            onRequestAutoAdvance?.invoke()
                        }
                    }
                }
                mp.setOnErrorListener { _, _, _ ->
                    handler.post {
                        if (released.get()) return@post
                        if (activeDeck === newDeck) {
                            releaseDeck(newDeck)
                            activeDeck = null
                            isLocalDeckAudible = false
                            onTrackLoadError?.invoke(uriString)
                        }
                    }
                    true
                }
                mp.setDataSource(appContext, Uri.parse(uriString))
                mp.prepareAsync()
            }.onFailure {
                releaseDeck(newDeck)
                if (activeDeck === newDeck) activeDeck = null
                isLocalDeckAudible = false
                onTrackLoadError?.invoke(uriString)
            }
        }
    }

    fun seekToStartAndResume() {
        if (released.get()) return
        handler.post {
            val deck = activeDeck ?: return@post
            if (!deck.prepared) return@post
            wantPlaying = true
            pausedByLifecycle = false
            runCatching {
                deck.player.seekTo(0)
                if (!deck.player.isPlaying) deck.player.start()
                autoAdvanceDispatchedForUri = null
                isLocalDeckAudible = true
            }
            scheduleTicker()
        }
    }

    fun pauseSmoothly() {
        if (released.get()) return
        handler.post {
            pausedByLifecycle = true
            val deck = activeDeck
            fadingDeck?.let { releaseDeck(it); fadingDeck = null }
            if (deck != null && deck.prepared) {
                runCatching {
                    deck.player.setVolume(0f, 0f)
                    if (deck.player.isPlaying) deck.player.pause()
                }
            }
            isLocalDeckAudible = false
        }
    }

    fun stopAll() {
        if (released.get()) return
        handler.post {
            wantPlaying = false
            pausedByLifecycle = false
            crossfadeActive = false
            activeDeck?.let { releaseDeck(it) }
            fadingDeck?.let { releaseDeck(it) }
            activeDeck = null
            fadingDeck = null
            currentUri = null
            isLocalDeckAudible = false
        }
    }

    fun updateMixAndEvent(
        audible: Boolean,
        musicVolume: Float,
        musicState: EmberMusicState,
        musicIntensity: Float,
    ) {
        if (released.get()) return
        val eventScale = when (musicState) {
            EmberMusicState.COUNTDOWN -> 0.78f
            EmberMusicState.ACCELERATION -> 0.86f + musicIntensity * 0.12f
            EmberMusicState.DRIFTING -> 0.96f
            EmberMusicState.NITRO -> 1.00f
            EmberMusicState.FINAL_STRETCH -> 1.00f
            EmberMusicState.VICTORY -> 0.92f
            EmberMusicState.IDLE -> 0.68f
        }
        val base = if (audible) musicVolume.coerceIn(0f, 1f) else 0f
        targetBaseVolume = base
        targetEventScale = eventScale.coerceIn(0f, 1f)

        handler.post {
            if (released.get()) return@post
            if (!audible || base <= 0.001f) {
                activeDeck?.let { d ->
                    if (d.prepared) runCatching {
                        d.currentGain = 0f
                        d.player.setVolume(0f, 0f)
                        if (d.player.isPlaying) d.player.pause()
                    }
                }
                isLocalDeckAudible = false
            } else if (wantPlaying) {
                pausedByLifecycle = false
                activeDeck?.let { d ->
                    if (d.prepared) {
                        runCatching { if (!d.player.isPlaying) d.player.start() }
                        isLocalDeckAudible = true
                        scheduleTicker()
                    }
                }
            }
        }
    }

    private fun needTicker(): Boolean {
        return crossfadeActive || (wantPlaying && !pausedByLifecycle && activeDeck?.prepared == true && targetBaseVolume > 0.001f)
    }

    private fun scheduleTicker() {
        if (!tickerScheduled && !released.get() && needTicker()) {
            tickerScheduled = true
            handler.postDelayed(tickRunnable, 30L)
        }
    }

    private fun onTick() {
        val desiredGain = (targetBaseVolume * targetEventScale).coerceIn(0f, 1f)
        smoothedOutputGain += (desiredGain - smoothedOutputGain) * 0.22f
        val cur = activeDeck
        val out = fadingDeck

        if (crossfadeActive) {
            val elapsed = (android.os.SystemClock.uptimeMillis() - crossfadeStartMs).coerceAtLeast(0L)
            val t = (elapsed.toFloat() / crossfadeDurationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
            val (gOut, gIn) = EmberMusicDirector.crossfadeGains(t)

            if (cur != null && cur.prepared) {
                val gainIn = (smoothedOutputGain * gIn).coerceIn(0f, 1f)
                if (abs(gainIn - cur.currentGain) > 0.003f) {
                    cur.currentGain = gainIn
                    runCatching { cur.player.setVolume(gainIn, gainIn) }
                }
            }
            if (out != null && out.prepared) {
                val gainOut = (smoothedOutputGain * gOut).coerceIn(0f, 1f)
                out.currentGain = gainOut
                runCatching { out.player.setVolume(gainOut, gainOut) }
            }
            if (t >= 1f) {
                crossfadeActive = false
                out?.let { releaseDeck(it) }
                fadingDeck = null
            }
        } else if (cur != null && cur.prepared) {
            if (abs(smoothedOutputGain - cur.currentGain) > 0.004f) {
                cur.currentGain = smoothedOutputGain
                runCatching { cur.player.setVolume(smoothedOutputGain, smoothedOutputGain) }
            }
        }

        // Pre-end seamless crossfade lookahead when duration >= 5s
        if (cur != null && cur.prepared && wantPlaying && !pausedByLifecycle && autoAdvanceDispatchedForUri != cur.uri) {
            runCatching {
                if (cur.player.isPlaying) {
                    val dur = cur.player.duration
                    val pos = cur.player.currentPosition
                    if (dur >= 5000 && pos in 1 until dur && (dur - pos) <= 1300) {
                        autoAdvanceDispatchedForUri = cur.uri
                        onRequestAutoAdvance?.invoke()
                    }
                }
            }
        }
        isLocalDeckAudible = wantPlaying && !pausedByLifecycle && targetBaseVolume > 0.001f && cur?.prepared == true
    }

    private fun releaseDeck(deck: Deck) {
        runCatching {
            if (deck.player.isPlaying) deck.player.stop()
        }
        runCatching { deck.player.reset() }
        runCatching { deck.player.release() }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        isLocalDeckAudible = false
        handler.post {
            activeDeck?.let { releaseDeck(it) }
            fadingDeck?.let { releaseDeck(it) }
            activeDeck = null
            fadingDeck = null
            thread.quitSafely()
        }
    }

    companion object {
        fun resolveTrackDisplayName(context: Context, uri: Uri): String {
            var raw: String? = null
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) raw = cursor.getString(idx)
                    }
                }
            }
            val cleaned = (raw ?: uri.lastPathSegment ?: "Local Track")
                .substringAfterLast('/')
                .substringBeforeLast('.', missingDelimiterValue = raw ?: uri.lastPathSegment ?: "Local Track")
                .trim()
            return cleaned.ifEmpty { "Local Track" }.take(42)
        }
    }
}
