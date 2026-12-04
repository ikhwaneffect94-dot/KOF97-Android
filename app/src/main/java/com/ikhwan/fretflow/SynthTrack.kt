package com.ikhwan.fretflow

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Small original synthesized demo riff. It intentionally avoids shipping
 * commercial Guitar Hero music or other copyrighted audio.
 */
class SynthTrack {
    @Volatile
    private var running = false

    private var output: AudioTrack? = null
    private var worker: Thread? = null

    fun start(bpm: Int, introMs: Long) {
        stop()

        val sampleRate = 22050
        val minBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBytes <= 0) return

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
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
            .setBufferSizeInBytes(minBytes.coerceAtLeast(8192))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        output = track
        running = true
        track.play()

        worker = Thread({
            val buffer = ShortArray(1024)
            var samplePosition = 0L

            while (running) {
                for (i in buffer.indices) {
                    val absoluteMs = samplePosition * 1000.0 / sampleRate
                    val musicMs = absoluteMs - introMs.toDouble()
                    val value = if (musicMs < 0.0) {
                        0.0
                    } else {
                        synthSample(musicMs, bpm)
                    }
                    buffer[i] = (value * Short.MAX_VALUE)
                        .toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                    samplePosition++
                }

                try {
                    val written = track.write(
                        buffer,
                        0,
                        buffer.size,
                        AudioTrack.WRITE_BLOCKING
                    )
                    if (written < 0) break
                } catch (_: IllegalStateException) {
                    break
                }
            }
        }, "FretFlow-Audio")

        worker?.start()
    }

    private fun synthSample(musicMs: Double, bpm: Int): Double {
        val beatMs = 60000.0 / bpm.toDouble()
        val beatIndex = (musicMs / beatMs).toInt()
        val withinBeat = (musicMs % beatMs) / 1000.0

        val riff = doubleArrayOf(
            82.41, 110.00, 123.47, 146.83,
            164.81, 146.83, 123.47, 110.00
        )
        val frequency = riff[beatIndex % riff.size]
        val noteEnvelope = if (withinBeat < 0.27) exp(-withinBeat * 6.2) else 0.0
        val phase = 2.0 * PI * frequency * withinBeat
        val guitar = (
            sin(phase) +
            0.28 * sin(phase * 2.0) +
            0.10 * sin(phase * 3.0)
        ) * noteEnvelope * 0.24

        val kick = if (beatIndex % 4 == 0 && withinBeat < 0.12) {
            sin(2.0 * PI * (58.0 - withinBeat * 90.0) * withinBeat) *
                exp(-withinBeat * 23.0) * 0.30
        } else {
            0.0
        }

        val snare = if (beatIndex % 4 == 2 && withinBeat < 0.075) {
            sin(2.0 * PI * 185.0 * withinBeat) *
                exp(-withinBeat * 42.0) * 0.13
        } else {
            0.0
        }

        return tanh((guitar + kick + snare) * 2.1) * 0.70
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null

        val oldTrack = output
        output = null
        try {
            oldTrack?.pause()
            oldTrack?.flush()
            oldTrack?.stop()
        } catch (_: IllegalStateException) {
            // The audio thread may already have stopped the track.
        } finally {
            oldTrack?.release()
        }
    }
}
