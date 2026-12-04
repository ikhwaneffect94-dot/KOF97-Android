package com.ikhwan.fretflow

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

data class DecodedVgs(
    val wavFile: File,
    val sampleRate: Int,
    val sourceChannels: Int,
    val durationMs: Long
)

/**
 * Decoder for the Harmonix VgS! container used by GH1/GH2 PS2.
 *
 * VGS stores one PS-ADPCM stream per channel in 0x10-byte frames.
 * The source is imported by the user from storage and decoded to the app cache;
 * no game audio is bundled in the repository or APK.
 */
object Gh2VgsDecoder {
    private const val HEADER_SIZE = 0x80
    private const val FRAME_SIZE = 0x10
    private const val SAMPLES_PER_FRAME = 28

    private val coef0 = doubleArrayOf(0.0, 0.9375, 1.796875, 1.53125, 1.90625)
    private val coef1 = doubleArrayOf(0.0, 0.0, -0.8125, -0.859375, -0.9375)

    fun decode(input: InputStream, cacheDir: File, outputName: String): DecodedVgs {
        val bytes = input.use { it.readBytes() }
        require(bytes.size >= HEADER_SIZE) { "File VGS terlalu kecil atau header terpotong." }
        require(String(bytes, 0, 4, Charsets.US_ASCII) == "VgS!") {
            "Header VGS tidak dikenal. File harus memakai format Harmonix VgS!."
        }

        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val sampleRates = mutableListOf<Int>()
        val frameCounts = mutableListOf<Int>()

        for (i in 0 until 8) {
            val offset = 0x08 + i * 8
            val rate = header.getInt(offset)
            val frames = header.getInt(offset + 4)
            if (rate == 0) break
            require(rate in 8000..48000 && frames > 0) {
                "Metadata channel VGS tidak valid."
            }
            sampleRates.add(rate)
            frameCounts.add(frames)
        }

        require(sampleRates.isNotEmpty()) { "VGS tidak memiliki channel audio." }

        // GH2 can mark a final stream at half sample rate; use the same-rate group,
        // matching the common Harmonix VGS readers.
        val sampleRate = sampleRates.first()
        val channels = sampleRates.takeWhile { it == sampleRate }.size
        require(channels in 1..8) { "Jumlah channel VGS tidak didukung." }

        val framesPerChannel = frameCounts.take(channels).minOrNull() ?: 0
        require(framesPerChannel > 0) { "Data frame VGS kosong." }

        val required = HEADER_SIZE.toLong() +
            framesPerChannel.toLong() * channels.toLong() * FRAME_SIZE.toLong()
        require(required <= bytes.size.toLong()) {
            "Data VGS terpotong. Periksa file audio yang diekstrak."
        }

        val outputFrames = framesPerChannel.toLong() * SAMPLES_PER_FRAME.toLong()
        val dataBytes = outputFrames * 4L
        require(dataBytes <= Int.MAX_VALUE.toLong()) { "File VGS terlalu panjang untuk WAV sementara di perangkat ini." }

        if (!cacheDir.exists()) cacheDir.mkdirs()
        val safeName = outputName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(48)
            .ifBlank { "gh2-track" }
        val target = File(cacheDir, "fretflow-$safeName.wav")
        val temp = File(cacheDir, "fretflow-$safeName.part")

        val predictors = IntArray(channels)
        val history1 = IntArray(channels)
        val history2 = IntArray(channels)
        val decoded = Array(channels) { ShortArray(SAMPLES_PER_FRAME) }

        try {
            BufferedOutputStream(FileOutputStream(temp)).use { out ->
                out.write(wavHeader(sampleRate, dataBytes.toInt()))

                val pcmBuffer = ByteBuffer.allocate(SAMPLES_PER_FRAME * 4)
                    .order(ByteOrder.LITTLE_ENDIAN)

                for (frameIndex in 0 until framesPerChannel) {
                    for (channel in 0 until channels) {
                        val offset = HEADER_SIZE + (frameIndex * channels + channel) * FRAME_SIZE
                        decodeFrame(
                            bytes,
                            offset,
                            predictors,
                            history1,
                            history2,
                            decoded[channel],
                            channel
                        )
                    }

                    pcmBuffer.clear()
                    for (sampleIndex in 0 until SAMPLES_PER_FRAME) {
                        var left = 0
                        var right = 0
                        var leftCount = 0
                        var rightCount = 0

                        for (channel in 0 until channels) {
                            val sample = decoded[channel][sampleIndex].toInt()
                            if (channels == 1 || channel % 2 == 0) {
                                left += sample
                                leftCount++
                            } else {
                                right += sample
                                rightCount++
                            }
                        }

                        if (channels == 1) {
                            right = left
                            rightCount = leftCount
                        } else if (rightCount == 0) {
                            right = left
                            rightCount = leftCount
                        }

                        val leftOut = (left.toDouble() / leftCount.coerceAtLeast(1)).roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        val rightOut = (right.toDouble() / rightCount.coerceAtLeast(1)).roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())

                        pcmBuffer.putShort(leftOut.toShort())
                        pcmBuffer.putShort(rightOut.toShort())
                    }
                    out.write(pcmBuffer.array())
                }
            }

            if (target.exists()) target.delete()
            check(temp.renameTo(target)) { "Gagal menyimpan audio hasil decode ke cache aplikasi." }
        } catch (error: Exception) {
            temp.delete()
            throw error
        }

        val durationMs = outputFrames * 1000L / sampleRate.toLong()
        return DecodedVgs(target, sampleRate, channels, durationMs)
    }

    private fun decodeFrame(
        data: ByteArray,
        offset: Int,
        predictors: IntArray,
        history1: IntArray,
        history2: IntArray,
        out: ShortArray,
        channel: Int
    ) {
        val header = data[offset].toInt() and 0xFF
        var predictor = (header ushr 4) and 0x0F
        var shift = header and 0x0F
        if (predictor > 4) predictor = 0
        if (shift > 12) shift = 9

        predictors[channel] = predictor
        val c0 = coef0[predictor]
        val c1 = coef1[predictor]

        for (i in 0 until SAMPLES_PER_FRAME) {
            val packed = data[offset + 2 + i / 2].toInt() and 0xFF
            val nibble = if (i % 2 == 0) {
                packed and 0x0F
            } else {
                (packed ushr 4) and 0x0F
            }
            val signed = if (nibble >= 8) nibble - 16 else nibble
            val residual = (signed shl (12 - shift))
            val filtered = residual + (c0 * history1[channel] + c1 * history2[channel]).roundToInt()
            val sample = filtered.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())

            out[i] = sample.toShort()
            history2[channel] = history1[channel]
            history1[channel] = sample
        }
    }

    private fun wavHeader(sampleRate: Int, dataSize: Int): ByteArray {
        val buffer = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize + 36)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1)
        buffer.putShort(2)
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * 4)
        buffer.putShort(4)
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        return buffer.array()
    }
}
