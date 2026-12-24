package com.kiosk.launcher.selfimprovement

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import java.util.Random
import kotlin.concurrent.thread
import kotlin.math.sin

/**
 * Lightweight offline ambient sound synthesizer (zero bundled audio assets).
 * Supports Rain (filtered pink-ish noise + soft droplet swells), Brown noise,
 * and softened White noise via streaming 16-bit mono PCM.
 */
class AmbientNoiseEngine(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val lock = Any()

    @Volatile
    private var playing = false

    @Volatile
    private var currentSound: String = AmbientSounds.OFF

    private var worker: Thread? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            stop()
        }
    }

    fun activeSound(): String = if (playing) currentSound else AmbientSounds.OFF

    fun play(sound: String) {
        val normalized = if (AmbientSounds.ALL.contains(sound)) sound else AmbientSounds.OFF
        if (normalized == AmbientSounds.OFF) {
            stop()
            return
        }
        synchronized(lock) {
            if (playing && currentSound == normalized) return
            stopLocked()
            if (!requestFocus()) {
                return
            }
            currentSound = normalized
            playing = true
            worker = thread(start = true, isDaemon = true, name = "ironclax-ambient-$normalized") {
                streamLoop(normalized)
            }
        }
    }

    fun stop() {
        synchronized(lock) {
            stopLocked()
        }
    }

    private fun stopLocked() {
        playing = false
        currentSound = AmbientSounds.OFF
        val existing = worker
        worker = null
        existing?.interrupt()
        abandonFocus()
    }

    private fun requestFocus(): Boolean {
        val am = audioManager ?: return true
        return runCatching {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(focusListener)
                    .setAcceptsDelayedFocusGain(false)
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
            result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(true)
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusListener)
            }
        }
    }

    private fun streamLoop(sound: String) {
        val sampleRate = 22_050
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val bufferSamples = (minBuf / 2).coerceAtLeast(2048)
        val buffer = ShortArray(bufferSamples)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSamples * 2 * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        val rng = Random(System.nanoTime())
        var brown = 0.0
        var lp1 = 0.0
        var lp2 = 0.0
        var swellPhase = 0.0
        var sampleIndex = 0L
        val fadeSamples = sampleRate / 2 // 0.5s gentle fade-in

        runCatching {
            track.play()
            while (playing && !Thread.currentThread().isInterrupted) {
                for (i in 0 until bufferSamples) {
                    val white = rng.nextDouble() * 2.0 - 1.0
                    val sample = when (sound) {
                        AmbientSounds.BROWN -> {
                            brown = (brown + 0.025 * white) / 1.025
                            (brown * 2.8).coerceIn(-0.95, 0.95) * 0.42
                        }
                        AmbientSounds.RAIN -> {
                            // Soft pink-like low-pass bed with gentle breeze modulation.
                            lp1 = lp1 * 0.92 + white * 0.08
                            lp2 = lp2 * 0.97 + lp1 * 0.03
                            swellPhase += 0.00018
                            val breeze = 0.72 + 0.28 * sin(swellPhase)
                            val drop = if (rng.nextInt(4200) == 0) (rng.nextDouble() - 0.5) * 0.45 else 0.0
                            ((lp1 * 0.65 + lp2 * 1.15 + drop) * breeze).coerceIn(-0.9, 0.9) * 0.36
                        }
                        else -> {
                            // Softened white noise (slight high-cut so it isn't harsh).
                            lp1 = lp1 * 0.45 + white * 0.55
                            lp1.coerceIn(-0.9, 0.9) * 0.20
                        }
                    }
                    val env = if (sampleIndex < fadeSamples) {
                        sampleIndex.toDouble() / fadeSamples.toDouble()
                    } else {
                        1.0
                    }
                    sampleIndex += 1L
                    buffer[i] = (sample * env * 32767.0).toInt().coerceIn(-32767, 32767).toShort()
                }
                val written = track.write(buffer, 0, bufferSamples)
                if (written < 0) break
            }
        }
        runCatching { track.stop() }
        runCatching { track.release() }
    }
}
