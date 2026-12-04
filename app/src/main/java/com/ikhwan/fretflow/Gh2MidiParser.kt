package com.ikhwan.fretflow

import java.io.InputStream
import kotlin.math.roundToLong

data class Gh2ChartNote(val hitAtMs: Long, val lane: Int)

data class ParsedGh2Chart(
    val notesByDifficulty: Map<String, List<Gh2ChartNote>>,
    val durationMs: Long
)

/**
 * Reads the original Guitar Hero 1/2 MIDI note layout.
 * The game disc's MIDI charts are small; no full disc image is needed here.
 */
object Gh2MidiParser {
    private data class RawNote(val tick: Long, val midiNote: Int)
    private data class TempoChange(val tick: Long, val microsPerQuarter: Int)
    private data class MidiTrack(val name: String, val notes: List<RawNote>)

    fun parse(input: InputStream): ParsedGh2Chart {
        val bytes = input.use { it.readBytes() }
        val file = Cursor(bytes)

        require(file.ascii(4) == "MThd") { "File ini bukan Standard MIDI (.mid)." }
        val headerLength = file.uint32().toInt()
        require(headerLength >= 6 && headerLength <= file.remaining()) {
            "Header MIDI tidak valid."
        }

        val format = file.uint16()
        val trackCount = file.uint16()
        val division = file.uint16()
        require(format == 0 || format == 1) { "Format MIDI 2 belum didukung." }
        require((division and 0x8000) == 0 && division > 0) {
            "MIDI memakai SMPTE timing; format ini belum didukung."
        }
        file.skip(headerLength - 6)

        val tracks = mutableListOf<MidiTrack>()
        val tempoChanges = mutableListOf(TempoChange(0L, 500000))

        repeat(trackCount) {
            if (file.remaining() < 8) return@repeat
            val chunkName = file.ascii(4)
            val chunkLength = file.uint32().toInt()
            require(chunkLength >= 0 && chunkLength <= file.remaining()) {
                "Panjang track MIDI tidak valid."
            }
            val trackEnd = file.position + chunkLength

            if (chunkName == "MTrk") {
                var tick = 0L
                var runningStatus = 0
                var trackName = ""
                val notes = mutableListOf<RawNote>()

                while (file.position < trackEnd) {
                    tick += file.variableLength()
                    var statusOrData = file.byte()
                    var firstData: Int? = null

                    if (statusOrData < 0x80) {
                        firstData = statusOrData
                        statusOrData = runningStatus
                    } else if (statusOrData in 0x80..0xEF) {
                        runningStatus = statusOrData
                    }

                    when {
                        statusOrData == 0xFF -> {
                            val metaType = file.byte()
                            val length = file.variableLength().toInt()
                            require(length >= 0 && file.position + length <= trackEnd) {
                                "Event metadata MIDI terpotong."
                            }
                            when (metaType) {
                                0x03 -> trackName = file.utf8(length)
                                0x51 -> {
                                    if (length == 3) {
                                        val a = file.byte()
                                        val b = file.byte()
                                        val c = file.byte()
                                        tempoChanges.add(
                                            TempoChange(tick, (a shl 16) or (b shl 8) or c)
                                        )
                                    } else {
                                        file.skip(length)
                                    }
                                }
                                else -> file.skip(length)
                            }
                            if (metaType == 0x2F) break
                        }

                        statusOrData == 0xF0 || statusOrData == 0xF7 -> {
                            val length = file.variableLength().toInt()
                            file.skip(length)
                            runningStatus = 0
                        }

                        statusOrData in 0x80..0xEF -> {
                            val command = statusOrData and 0xF0
                            val data1 = firstData ?: file.byte()
                            val oneByteCommand = command == 0xC0 || command == 0xD0
                            val data2 = if (oneByteCommand) 0 else file.byte()

                            if (command == 0x90 && data2 > 0) {
                                notes.add(RawNote(tick, data1))
                            }
                        }

                        else -> {
                            // Skip uncommon system messages safely.
                            val dataLength = when (statusOrData) {
                                0xF1, 0xF3 -> 1
                                0xF2 -> 2
                                else -> 0
                            }
                            file.skip(dataLength)
                            runningStatus = 0
                        }
                    }
                }

                tracks.add(MidiTrack(trackName, notes))
            }

            file.position = trackEnd
        }

        val guitarTracks = tracks.filter {
            it.name.trim().uppercase().startsWith("PART GUITAR")
        }.ifEmpty {
            tracks.filter { track -> track.notes.any { it.midiNote in 60..100 } }
        }

        require(guitarTracks.isNotEmpty()) {
            "Track gitar tidak ditemukan. Pastikan memilih notes.mid Guitar Hero II."
        }

        val sortedTempos = tempoChanges
            .filter { it.microsPerQuarter > 0 }
            .sortedBy { it.tick }

        fun tickToMs(targetTick: Long): Long {
            var currentTick = 0L
            var currentTempo = 500000
            var elapsedMicros = 0.0

            for (change in sortedTempos) {
                if (change.tick > targetTick) break
                if (change.tick >= currentTick) {
                    elapsedMicros +=
                        (change.tick - currentTick).toDouble() *
                        currentTempo.toDouble() / division.toDouble()
                    currentTick = change.tick
                    currentTempo = change.microsPerQuarter
                }
            }

            elapsedMicros +=
                (targetTick - currentTick).coerceAtLeast(0L).toDouble() *
                currentTempo.toDouble() / division.toDouble()

            return (elapsedMicros / 1000.0).roundToLong()
        }

        val ranges = linkedMapOf(
            "Easy" to 60,
            "Medium" to 72,
            "Hard" to 84,
            "Expert" to 96
        )

        val parsed = linkedMapOf<String, List<Gh2ChartNote>>()
        for ((difficulty, baseNote) in ranges) {
            val chartNotes = guitarTracks
                .flatMap { track -> track.notes }
                .mapNotNull { raw ->
                    val lane = raw.midiNote - baseNote
                    if (lane in 0..4) Gh2ChartNote(tickToMs(raw.tick), lane) else null
                }
                .sortedBy { it.hitAtMs }

            if (chartNotes.isNotEmpty()) parsed[difficulty] = chartNotes
        }

        require(parsed.isNotEmpty()) {
            "Chart MIDI terbaca, tetapi tidak ada not lima fret GH1/GH2 yang dikenali."
        }

        val duration = parsed.values.flatten().maxOfOrNull { it.hitAtMs } ?: 0L
        return ParsedGh2Chart(parsed, duration)
    }

    private class Cursor(
        private val data: ByteArray,
        var position: Int = 0,
        private val end: Int = data.size
    ) {
        fun remaining(): Int = end - position

        fun byte(): Int {
            require(position < end) { "Data MIDI terpotong." }
            return data[position++].toInt() and 0xFF
        }

        fun uint16(): Int = (byte() shl 8) or byte()

        fun uint32(): Long =
            (byte().toLong() shl 24) or
            (byte().toLong() shl 16) or
            (byte().toLong() shl 8) or
            byte().toLong()

        fun ascii(count: Int): String {
            require(count >= 0 && position + count <= end) { "Chunk MIDI tidak valid." }
            val value = String(data, position, count, Charsets.US_ASCII)
            position += count
            return value
        }

        fun utf8(count: Int): String {
            require(count >= 0 && position + count <= end) { "Metadata MIDI tidak valid." }
            val value = String(data, position, count, Charsets.UTF_8)
            position += count
            return value
        }

        fun variableLength(): Long {
            var value = 0L
            var current: Int
            var count = 0
            do {
                current = byte()
                value = (value shl 7) or (current and 0x7F).toLong()
                count++
                require(count <= 4) { "Variable-length MIDI tidak valid." }
            } while ((current and 0x80) != 0)
            return value
        }

        fun skip(count: Int) {
            require(count >= 0 && position + count <= end) { "Data MIDI terpotong." }
            position += count
        }
    }
}
