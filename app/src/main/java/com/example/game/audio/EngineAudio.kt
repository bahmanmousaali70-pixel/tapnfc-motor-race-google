package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.game.math.MathUtil
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Offline procedural inline-4 racing motorcycle audio synthesizer:
 * - Layered firing harmonics + exhaust rasp driven smoothly by live RPM & throttle
 * - Crisp gearshift cut & exhaust pop burst
 * - Filtered wind rush at high speed
 * - Subtle tire slide screech hiss during hard braking/drifts
 * - Countdown, checkpoint & race finish chimes
 * Zero external audio files needed, works 100% offline with clean lifecycle management.
 */
class EngineAudio {
    private val sampleRate = 22050
    private var running = false
    private var audioThread: Thread? = null
    private var track: AudioTrack? = null

    @Volatile var enabled = true
    @Volatile var active = false
    @Volatile private var targetRpm = 1800f
    @Volatile private var throttleLoad = 0f
    @Volatile private var speedKmh = 0f
    @Volatile private var driftIntensity = 0f
    @Volatile private var shiftPopTimer = 0f
    @Volatile private var chimeFreq = 0f
    @Volatile private var chimeTimer = 0f

    fun update(rpm: Float, throttle: Boolean, speedKmh: Float, drift: Float) {
        this.targetRpm = rpm
        this.throttleLoad = if (throttle) 1.0f else 0.15f
        this.speedKmh = speedKmh
        this.driftIntensity = drift
    }

    fun triggerShiftPop() {
        shiftPopTimer = 0.085f
    }

    fun triggerChime(freqHz: Float, durationSec: Float = 0.18f) {
        chimeFreq = freqHz
        chimeTimer = durationSec
    }

    fun start() {
        if (running) return
        running = true
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(2048)

        val audioTrack = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (_: Exception) {
            running = false
            return
        }

        track = audioTrack
        try {
            audioTrack.play()
        } catch (_: Exception) {
            running = false
            return
        }

        audioThread = thread(start = true, isDaemon = true, name = "MotoAudioThread") {
            val chunk = ShortArray(512)
            var phase1 = 0.0
            var phase2 = 0.0
            var phase3 = 0.0
            var chimePhase = 0.0
            var smoothedRpm = 1800f
            var smoothedLoad = 0.15f
            var prevNoise = 0f
            val dt = 1f / sampleRate

            while (running) {
                if (!enabled) {
                    chunk.fill(0)
                    try {
                        audioTrack.write(chunk, 0, chunk.size)
                        Thread.sleep(16)
                    } catch (_: Exception) {
                        break
                    }
                    continue
                }

                val isPlaying = active
                val rpmNow = targetRpm
                val loadNow = if (isPlaying) throttleLoad else 0.0f
                val driftNow = if (isPlaying) driftIntensity else 0f
                val windGain = if (isPlaying) MathUtil.clamp((speedKmh - 45f) / 240f, 0f, 0.22f) else 0f

                for (i in chunk.indices) {
                    smoothedRpm += (rpmNow - smoothedRpm) * 0.0028f
                    smoothedLoad += (loadNow - smoothedLoad) * 0.0018f

                    // Inline-4 sportbike fires twice per crankshaft revolution
                    val baseHz = (smoothedRpm / 60.0) * 2.0
                    phase1 = (phase1 + baseHz / sampleRate) % 1.0
                    phase2 = (phase2 + (baseHz * 2.0) / sampleRate) % 1.0
                    phase3 = (phase3 + (baseHz * 0.5) / sampleRate) % 1.0

                    var sig = 0f
                    if (isPlaying) {
                        val s1 = sin(phase1 * 2.0 * PI).toFloat()
                        val s2 = sin(phase2 * 2.0 * PI).toFloat()
                        val s3 = sin(phase3 * 2.0 * PI).toFloat()
                        // Subtle gritty saw-wave exhaust harmonic
                        val saw = ((phase1 * 2.0) - 1.0).toFloat()
                        val loadMix = 0.35f + 0.65f * smoothedLoad
                        val engineSample = (s1 * 0.42f + s2 * 0.24f + s3 * 0.16f + saw * 0.18f) *
                            loadMix * 0.30f

                        // Wind rush & subtle tire hiss
                        val white = (Random.nextFloat() * 2f - 1f)
                        val lowNoise = prevNoise * 0.85f + white * 0.15f
                        prevNoise = lowNoise
                        val wind = lowNoise * windGain
                        val tire = (white - lowNoise) * driftNow * 0.14f

                        // Crisp exhaust pop on upshift
                        var pop = 0f
                        if (shiftPopTimer > 0f) {
                            shiftPopTimer -= dt
                            pop = white * (shiftPopTimer / 0.085f) * 0.34f
                        }

                        sig = engineSample + wind + tire + pop
                    }

                    // UI countdown / checkpoint chime
                    if (chimeTimer > 0f) {
                        chimeTimer -= dt
                        chimePhase = (chimePhase + chimeFreq / sampleRate) % 1.0
                        val env = MathUtil.clamp(chimeTimer / 0.18f, 0f, 1f)
                        sig += sin(chimePhase * 2.0 * PI).toFloat() * env * 0.28f
                    }

                    val clamped = MathUtil.clamp(sig, -0.95f, 0.95f)
                    chunk[i] = (clamped * 32000f).toInt().toShort()
                }

                try {
                    audioTrack.write(chunk, 0, chunk.size)
                } catch (_: Exception) {
                    break
                }
            }
        }
    }

    fun release() {
        running = false
        try {
            audioThread?.join(250)
        } catch (_: Exception) {
        }
        audioThread = null
        try {
            track?.stop()
            track?.release()
        } catch (_: Exception) {
        }
        track = null
    }
}
