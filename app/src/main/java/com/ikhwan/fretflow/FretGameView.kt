package com.ikhwan.fretflow

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.io.File
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private enum class GameScreen { MENU, PLAYING, RESULTS }
private enum class ControlLayout { PS_PADS, FRET_KEYS }
private data class ChartNote(
    val hitAtMs: Long,
    val lane: Int,
    val sustainMs: Long,
    var judged: Boolean = false,
    var hitSuccessfully: Boolean = false
)

private data class ActiveSustain(
    val lane: Int,
    val endAtMs: Long,
    var lastTickAtMs: Long
)

class FretGameView(context: Context) : View(context) {
    companion object {
        private const val VIEW_W = 960f
        private const val VIEW_H = 540f
        private const val BPM = 112
        private const val INTRO_MS = 2400L
        private const val APPROACH_MS = 1800f
        private const val HIT_LINE_Y = 392f
        private const val SPAWN_Y = 112f
        private const val BOARD_LEFT = 250f
        private const val LANE_WIDTH = 92f
        private const val HIT_WINDOW_MS = 165L
        private const val MISS_WINDOW_MS = 175L
        private const val SYNC_STEP_MS = 25
    }

    var onImportMidiRequested: (() -> Unit)? = null
    var onImportAudioRequested: (() -> Unit)? = null

    private val laneColors = intArrayOf(
        Color.rgb(42, 220, 105),
        Color.rgb(244, 65, 82),
        Color.rgb(250, 207, 55),
        Color.rgb(57, 150, 255),
        Color.rgb(255, 145, 48)
    )
    private val laneLetters = arrayOf("G", "R", "Y", "B", "O")
    private val psMarks = arrayOf("□", "△", "×", "○", "R1")
    private val demoAudio = SynthTrack()
    private val importedAudio = ImportedAudioPlayer(context)
    private val notes = mutableListOf<ChartNote>()
    private val activeSustains = mutableListOf<ActiveSustain>()
    private val heldLanes = BooleanArray(5)
    private val preferences = context.getSharedPreferences("fretflow-settings", Context.MODE_PRIVATE)

    private var importedChart: ParsedGh2Chart? = null
    private var importedTitle = ""
    private var audioSelected = false
    private var audioDescription = "demo synth"
    private var selectedDifficulty = "Expert"
    private var syncOffsetMs = preferences.getInt("sync_offset_ms", 0).coerceIn(-500, 500)
    private var screen = GameScreen.MENU
    private var layout = ControlLayout.PS_PADS
    private var startElapsed = 0L
    private var lastNoteAtMs = 0L
    private var score = 0
    private var combo = 0
    private var bestCombo = 0
    private var hits = 0
    private var misses = 0
    private var perfects = 0
    private var judgementText = ""
    private var judgementUntil = 0L

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bold = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)

    init {
        isFocusable = true
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
    }

    fun loadGh2Chart(input: InputStream, title: String) {
        val parsed = Gh2MidiParser.parse(input)
        importedChart = parsed
        importedTitle = title.substringBeforeLast('.', title)
        selectedDifficulty = when {
            parsed.notesByDifficulty.containsKey("Expert") -> "Expert"
            parsed.notesByDifficulty.containsKey("Hard") -> "Hard"
            parsed.notesByDifficulty.containsKey("Medium") -> "Medium"
            else -> "Easy"
        }
        invalidate()
    }

    fun loadAudio(uri: Uri) {
        importedAudio.load(uri)
        audioSelected = true
        audioDescription = "audio selected"
        invalidate()
    }

    fun loadVgsAudio(
        input: InputStream,
        title: String,
        onComplete: (Result<DecodedVgs>) -> Unit
    ) {
        audioDescription = "decoding VGS..."
        invalidate()
        Thread({
            try {
                val decoded = Gh2VgsDecoder.decode(
                    input,
                    context.cacheDir,
                    title.substringBeforeLast('.')
                )
                post {
                    importedAudio.loadFile(decoded.wavFile)
                    audioSelected = true
                    audioDescription = "VGS ${decoded.sourceChannels}ch ${decoded.sampleRate}Hz"
                    invalidate()
                    onComplete(Result.success(decoded))
                }
            } catch (error: Exception) {
                post {
                    audioDescription = "audio not loaded"
                    invalidate()
                    onComplete(Result.failure(error))
                }
            }
        }, "FretFlow-VGS-Decode").start()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val scale = min(width / VIEW_W, height / VIEW_H)
        val offsetX = (width - VIEW_W * scale) / 2f
        val offsetY = (height - VIEW_H * scale) / 2f

        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scale, scale)

        drawBackground(canvas)
        when (screen) {
            GameScreen.MENU -> drawMenu(canvas)
            GameScreen.PLAYING -> {
                updateGame()
                if (screen == GameScreen.PLAYING) drawGame(canvas)
                else drawResults(canvas)
            }
            GameScreen.RESULTS -> drawResults(canvas)
        }

        canvas.restore()
        if (screen == GameScreen.PLAYING) postInvalidateOnAnimation()
    }

    private fun drawBackground(canvas: Canvas) {
        paint.shader = LinearGradient(
            0f, 0f, VIEW_W, VIEW_H,
            intArrayOf(
                Color.rgb(8, 12, 27),
                Color.rgb(17, 23, 43),
                Color.rgb(8, 10, 21)
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, VIEW_W, VIEW_H, paint)
        paint.shader = null

        paint.color = Color.argb(22, 96, 145, 255)
        paint.strokeWidth = 1f
        for (i in 0..10) {
            val x = i * 100f
            canvas.drawLine(x, 0f, x - 150f, VIEW_H, paint)
        }
        paint.color = Color.argb(18, 255, 255, 255)
        for (i in 0..5) {
            val y = 70f + i * 95f
            canvas.drawLine(0f, y, VIEW_W, y, paint)
        }
    }

    private fun drawMenu(canvas: Canvas) {
        drawText(canvas, "FRETFLOW", 480f, 88f, 62f, Color.WHITE, Paint.Align.CENTER, bold)
        drawText(
            canvas,
            "GH2 FIVE-FRET CHART PLAYER  •  NATIVE ANDROID",
            480f, 124f, 16f, Color.rgb(153, 177, 211), Paint.Align.CENTER, regular
        )

        drawPanel(canvas, 150f, 151f, 465f, 272f, layout == ControlLayout.PS_PADS)
        drawPanel(canvas, 495f, 151f, 810f, 272f, layout == ControlLayout.FRET_KEYS)

        drawText(canvas, "PS-STYLE PADS", 307f, 185f, 21f, Color.WHITE, Paint.Align.CENTER, bold)
        drawText(canvas, "ROUND BUTTONS", 307f, 211f, 14f, Color.rgb(173, 190, 218), Paint.Align.CENTER, regular)
        drawMiniPads(canvas, 307f, 243f)

        drawText(canvas, "FRET KEYS", 652f, 185f, 21f, Color.WHITE, Paint.Align.CENTER, bold)
        drawText(canvas, "FIVE LONG KEYS", 652f, 211f, 14f, Color.rgb(173, 190, 218), Paint.Align.CENTER, regular)
        drawMiniKeys(canvas, 652f, 243f)

        drawText(canvas, "DIFFICULTY   <   $selectedDifficulty   >", 480f, 309f, 18f, Color.rgb(245, 195, 76), Paint.Align.CENTER, bold)

        drawButton(canvas, 120f, 329f, 365f, 391f, "IMPORT GH2 MIDI", Color.rgb(43, 79, 127))
        drawButton(canvas, 385f, 329f, 625f, 391f, "IMPORT VGS / AUDIO", Color.rgb(43, 79, 127))
        drawButton(canvas, 645f, 329f, 840f, 391f, "PLAY", Color.rgb(245, 185, 61), true)

        val title = if (importedTitle.isBlank()) "Demo chart" else importedTitle
        val noteCount = importedChart?.notesByDifficulty?.get(selectedDifficulty)?.size
        drawText(
            canvas,
            "CHART: ${title.take(36)}  •  ${noteCount?.let { "$it notes" } ?: "not imported"}",
            480f, 420f, 16f, Color.WHITE, Paint.Align.CENTER, regular
        )
        drawText(
            canvas,
            "AUDIO: $audioDescription",
            480f, 444f, 14f, Color.rgb(153, 177, 211), Paint.Align.CENTER, regular
        )

        drawButton(canvas, 322f, 458f, 445f, 495f, "SYNC -25", Color.rgb(39, 53, 78))
        drawButton(canvas, 515f, 458f, 638f, 495f, "SYNC +25", Color.rgb(39, 53, 78))
        drawText(canvas, "${syncOffsetMs} ms", 480f, 483f, 16f, Color.WHITE, Paint.Align.CENTER, bold)
        drawText(
            canvas,
            "MIDI + VGS from your own disc copy  •  tap STRUM while holding fret keys",
            480f, 523f, 12f, Color.rgb(130, 150, 181), Paint.Align.CENTER, regular
        )
    }

    private fun drawButton(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        label: String,
        color: Int,
        darkText: Boolean = false
    ) {
        drawRoundRect(canvas, left, top, right, bottom, 13f, color)
        drawText(
            canvas, label, (left + right) / 2f, (top + bottom) / 2f + 6f,
            16f, if (darkText) Color.rgb(28, 25, 21) else Color.WHITE,
            Paint.Align.CENTER, bold
        )
    }

    private fun drawMiniPads(canvas: Canvas, centerX: Float, centerY: Float) {
        for (i in 0..4) {
            val x = centerX - 112f + i * 56f
            paint.color = laneColors[i]
            canvas.drawCircle(x, centerY, 20f, paint)
            drawText(canvas, laneLetters[i], x, centerY + 7f, 18f, Color.WHITE, Paint.Align.CENTER, bold)
        }
    }

    private fun drawMiniKeys(canvas: Canvas, centerX: Float, centerY: Float) {
        for (i in 0..4) {
            val x = centerX - 125f + i * 51f
            drawRoundRect(canvas, x, centerY - 17f, x + 43f, centerY + 20f, 7f, laneColors[i])
            drawText(canvas, laneLetters[i], x + 21.5f, centerY + 7f, 16f, Color.WHITE, Paint.Align.CENTER, bold)
        }
    }

    private fun drawPanel(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, selected: Boolean) {
        paint.color = if (selected) Color.argb(48, 245, 185, 61) else Color.argb(165, 22, 31, 53)
        canvas.drawRoundRect(RectF(left, top, right, bottom), 20f, 20f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = if (selected) 3f else 1.5f
        paint.color = if (selected) Color.rgb(245, 185, 61) else Color.rgb(67, 86, 119)
        canvas.drawRoundRect(RectF(left, top, right, bottom), 20f, 20f, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawGame(canvas: Canvas) {
        val elapsed = (SystemClock.elapsedRealtime() - startElapsed).coerceAtLeast(0L)

        val title = if (importedChart == null) "NEON REBELLION" else importedTitle.uppercase().take(28)
        drawText(canvas, title, 36f, 47f, 25f, Color.WHITE, Paint.Align.LEFT, bold)
        drawText(
            canvas,
            if (importedChart == null) "DEMO TRACK  •  112 BPM" else "GH2 MIDI CHART  •  $selectedDifficulty",
            38f, 72f, 14f, Color.rgb(143, 163, 194), Paint.Align.LEFT, regular
        )
        drawText(canvas, "SCORE", 770f, 33f, 14f, Color.rgb(149, 168, 198), Paint.Align.LEFT, bold)
        drawText(canvas, score.toString(), 770f, 68f, 32f, Color.WHITE, Paint.Align.LEFT, bold)
        drawText(canvas, "STREAK  " + combo.toString(), 770f, 97f, 17f, Color.rgb(245, 195, 76), Paint.Align.LEFT, bold)

        val board = RectF(BOARD_LEFT, 88f, BOARD_LEFT + 5f * LANE_WIDTH, 425f)
        paint.color = Color.argb(235, 7, 12, 25)
        canvas.drawRoundRect(board, 18f, 18f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.rgb(61, 80, 112)
        canvas.drawRoundRect(board, 18f, 18f, paint)
        paint.style = Paint.Style.FILL

        for (lane in 0..4) {
            val left = BOARD_LEFT + lane * LANE_WIDTH
            paint.color = if (lane % 2 == 0) Color.argb(38, 255, 255, 255) else Color.argb(20, 255, 255, 255)
            canvas.drawRect(left + 2f, 91f, left + LANE_WIDTH - 2f, 422f, paint)
            paint.color = Color.argb(70, 180, 198, 230)
            paint.strokeWidth = 1.2f
            canvas.drawLine(left, 94f, left, 422f, paint)
        }
        paint.color = Color.argb(80, 180, 198, 230)
        canvas.drawLine(BOARD_LEFT + 5f * LANE_WIDTH, 94f, BOARD_LEFT + 5f * LANE_WIDTH, 422f, paint)

        canvas.save()
        canvas.clipRect(board)
        for (note in notes) {
            val delta = note.hitAtMs - elapsed
            val tailDelta = note.hitAtMs + note.sustainMs - elapsed
            val sustainStillActive = note.hitSuccessfully && note.sustainMs > 0L && tailDelta >= -220L
            if (note.judged && !sustainStillActive) continue
            if (delta > APPROACH_MS.toLong() + 100L || tailDelta < -220L) continue

            val progress = 1f - (delta / APPROACH_MS)
            val headY = SPAWN_Y + (HIT_LINE_Y - SPAWN_Y) * progress
            val tailProgress = 1f - (tailDelta / APPROACH_MS)
            val tailY = SPAWN_Y + (HIT_LINE_Y - SPAWN_Y) * tailProgress
            val centerX = BOARD_LEFT + note.lane * LANE_WIDTH + LANE_WIDTH / 2f
            val top = min(headY, tailY)
            val bottom = max(headY, tailY)
            val noteRect = RectF(centerX - 23f, top - 10f, centerX + 23f, max(bottom, headY + 2f) + 10f)

            paint.color = Color.argb(
                55,
                Color.red(laneColors[note.lane]),
                Color.green(laneColors[note.lane]),
                Color.blue(laneColors[note.lane])
            )
            canvas.drawRoundRect(
                RectF(noteRect.left - 5f, noteRect.top - 4f, noteRect.right + 5f, noteRect.bottom + 4f),
                10f, 10f, paint
            )
            paint.color = laneColors[note.lane]
            canvas.drawRoundRect(noteRect, 8f, 8f, paint)
            paint.color = Color.argb(210, 255, 255, 255)
            canvas.drawRoundRect(
                RectF(centerX - 17f, headY - 6f, centerX + 17f, headY - 3f),
                2f, 2f, paint
            )
        }
        canvas.restore()

        paint.color = Color.argb(220, 255, 255, 255)
        paint.strokeWidth = 2f
        canvas.drawLine(BOARD_LEFT + 4f, HIT_LINE_Y, BOARD_LEFT + 5f * LANE_WIDTH - 4f, HIT_LINE_Y, paint)

        for (lane in 0..4) {
            val x = BOARD_LEFT + lane * LANE_WIDTH + LANE_WIDTH / 2f
            paint.color = Color.argb(55, Color.red(laneColors[lane]), Color.green(laneColors[lane]), Color.blue(laneColors[lane]))
            canvas.drawCircle(x, HIT_LINE_Y, 27f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 4f
            paint.color = laneColors[lane]
            canvas.drawCircle(x, HIT_LINE_Y, 17f, paint)
            paint.style = Paint.Style.FILL
        }

        if (SystemClock.elapsedRealtime() < judgementUntil) {
            drawText(canvas, judgementText, 480f, 82f, 22f, Color.rgb(255, 220, 117), Paint.Align.CENTER, bold)
        }

        drawControls(canvas)
        val progress = (elapsed.toFloat() / (lastNoteAtMs + INTRO_MS + 1100L).toFloat()).coerceIn(0f, 1f)
        drawRoundRect(canvas, 250f, 532f, 710f, 537f, 3f, Color.rgb(42, 54, 77))
        drawRoundRect(canvas, 250f, 532f, 250f + 460f * progress, 537f, 3f, Color.rgb(245, 185, 61))
    }

    private fun drawControls(canvas: Canvas) {
        for (lane in 0..4) {
            val centerX = BOARD_LEFT + lane * LANE_WIDTH + LANE_WIDTH / 2f
            if (layout == ControlLayout.PS_PADS) {
                paint.color = Color.argb(65, 0, 0, 0)
                canvas.drawCircle(centerX + 2f, 483f + 3f, 38f, paint)
                paint.color = laneColors[lane]
                canvas.drawCircle(centerX, 483f, 36f, paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                paint.color = Color.argb(220, 255, 255, 255)
                canvas.drawCircle(centerX, 483f, 29f, paint)
                paint.style = Paint.Style.FILL
                drawText(canvas, psMarks[lane], centerX, 492f, if (lane == 4) 18f else 25f, Color.WHITE, Paint.Align.CENTER, bold)
            } else {
                val rect = RectF(centerX - 38f, 439f, centerX + 38f, 524f)
                paint.color = Color.argb(75, 0, 0, 0)
                canvas.drawRoundRect(
                    RectF(rect.left + 3f, rect.top + 4f, rect.right + 3f, rect.bottom + 4f),
                    11f, 11f, paint
                )
                paint.color = laneColors[lane]
                canvas.drawRoundRect(rect, 11f, 11f, paint)
                paint.color = Color.argb(75, 255, 255, 255)
                canvas.drawRoundRect(
                    RectF(rect.left + 7f, rect.top + 7f, rect.right - 7f, rect.top + 15f),
                    4f, 4f, paint
                )
                drawText(canvas, laneLetters[lane], centerX, 492f, 29f, Color.WHITE, Paint.Align.CENTER, bold)
            }
        }

        paint.color = Color.rgb(245, 185, 61)
        canvas.drawCircle(824f, 482f, 38f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = Color.WHITE
        canvas.drawCircle(824f, 482f, 30f, paint)
        paint.style = Paint.Style.FILL
        drawText(canvas, "STRUM", 824f, 487f, 13f, Color.rgb(35, 29, 18), Paint.Align.CENTER, bold)
    }

    private fun drawResults(canvas: Canvas) {
        drawText(canvas, "TRACK COMPLETE", 480f, 145f, 48f, Color.WHITE, Paint.Align.CENTER, bold)
        drawText(canvas, score.toString(), 480f, 235f, 64f, Color.rgb(245, 195, 76), Paint.Align.CENTER, bold)

        val total = hits + misses
        val accuracy = if (total == 0) 0 else (hits * 100 / total)
        val grade = when {
            accuracy >= 95 -> "S RANK"
            accuracy >= 85 -> "A RANK"
            accuracy >= 70 -> "B RANK"
            accuracy >= 50 -> "C RANK"
            else -> "KEEP PRACTICING"
        }

        drawText(canvas, grade, 480f, 284f, 27f, Color.WHITE, Paint.Align.CENTER, bold)
        drawText(canvas, "ACCURACY  " + accuracy + "%", 480f, 331f, 20f, Color.rgb(175, 194, 222), Paint.Align.CENTER, regular)
        drawText(canvas, "PERFECT  " + perfects + "     HITS  " + hits + "     MISSES  " + misses, 480f, 367f, 19f, Color.rgb(175, 194, 222), Paint.Align.CENTER, regular)

        drawRoundRect(canvas, 350f, 405f, 610f, 477f, 18f, Color.rgb(245, 185, 61))
        drawText(canvas, "BACK TO MENU", 480f, 450f, 23f, Color.rgb(35, 29, 18), Paint.Align.CENTER, bold)
    }

    private fun drawText(
        canvas: Canvas,
        value: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        align: Paint.Align = Paint.Align.LEFT,
        typeface: Typeface = regular
    ) {
        paint.reset()
        paint.isAntiAlias = true
        paint.color = color
        paint.textSize = size
        paint.textAlign = align
        paint.typeface = typeface
        canvas.drawText(value, x, y, paint)
    }

    private fun drawRoundRect(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        radius: Float,
        color: Int
    ) {
        paint.style = Paint.Style.FILL
        paint.color = color
        canvas.drawRoundRect(RectF(left, top, right, bottom), radius, radius, paint)
    }

    private fun startGame() {
        demoAudio.stop()
        importedAudio.stop()
        notes.clear()
        activeSustains.clear()
        heldLanes.fill(false)
        score = 0
        combo = 0
        bestCombo = 0
        hits = 0
        misses = 0
        perfects = 0
        judgementText = ""

        val chart = importedChart
        if (chart != null) {
            val selected = chart.notesByDifficulty[selectedDifficulty].orEmpty()
            notes.addAll(
                selected.map {
                    ChartNote(
                        INTRO_MS + it.hitAtMs + syncOffsetMs.toLong(),
                        it.lane,
                        it.sustainMs
                    )
                }
            )
        } else {
            val beatMs = (60000.0 / BPM.toDouble()).toLong()
            val patterns = arrayOf(
                intArrayOf(0), intArrayOf(1), intArrayOf(2), intArrayOf(3),
                intArrayOf(4), intArrayOf(2), intArrayOf(0, 2), intArrayOf(1, 3),
                intArrayOf(2, 4), intArrayOf(1), intArrayOf(3), intArrayOf(0, 4),
                intArrayOf(2), intArrayOf(1, 2), intArrayOf(3), intArrayOf(4, 2)
            )
            for (beat in 0 until 64) {
                val pattern = patterns[beat % patterns.size]
                for (lane in pattern) notes.add(ChartNote(INTRO_MS + beat * beatMs, lane, 0L))
                if (beat % 4 == 3) {
                    notes.add(ChartNote(INTRO_MS + beat * beatMs + beatMs / 2L, (beat + 2) % 5, 0L))
                }
            }
        }

        notes.sortWith(compareBy<ChartNote> { it.hitAtMs }.thenBy { it.lane })
        lastNoteAtMs = notes.maxOfOrNull { it.hitAtMs + it.sustainMs } ?: INTRO_MS
        startElapsed = SystemClock.elapsedRealtime()
        screen = GameScreen.PLAYING

        if (audioSelected) {
            importedAudio.start(INTRO_MS)
        } else if (chart == null) {
            demoAudio.start(BPM, INTRO_MS)
        }
        invalidate()
    }

    private fun updateGame() {
        val elapsed = (SystemClock.elapsedRealtime() - startElapsed).coerceAtLeast(0L)

        val sustainIterator = activeSustains.iterator()
        while (sustainIterator.hasNext()) {
            val sustain = sustainIterator.next()
            if (elapsed >= sustain.endAtMs) {
                sustainIterator.remove()
            } else if (heldLanes[sustain.lane]) {
                val ticks = (elapsed - sustain.lastTickAtMs) / 100L
                if (ticks > 0L) {
                    score += (ticks * 25L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    sustain.lastTickAtMs += ticks * 100L
                }
            } else {
                // Do not award missed sustain ticks if the fret was released.
                sustain.lastTickAtMs = elapsed
            }
        }

        for (note in notes) {
            if (!note.judged && elapsed > note.hitAtMs + MISS_WINDOW_MS) {
                note.judged = true
                misses++
                combo = 0
                judgementText = "MISS"
                judgementUntil = SystemClock.elapsedRealtime() + 280L
            }
        }

        if (elapsed > lastNoteAtMs + 1150L) {
            screen = GameScreen.RESULTS
            demoAudio.stop()
            importedAudio.stop()
        }
    }

    private fun attemptHit(lane: Int) {
        if (screen != GameScreen.PLAYING || lane !in 0..4) return
        val elapsed = (SystemClock.elapsedRealtime() - startElapsed).coerceAtLeast(0L)
        val candidate = notes
            .asSequence()
            .filter { !it.judged && it.lane == lane }
            .minByOrNull { abs(it.hitAtMs - elapsed) }

        if (candidate == null) {
            judgementText = "NO NOTE"
            judgementUntil = SystemClock.elapsedRealtime() + 220L
            return
        }

        val difference = abs(candidate.hitAtMs - elapsed)
        if (difference > HIT_WINDOW_MS) {
            judgementText = if (candidate.hitAtMs > elapsed) "EARLY" else "LATE"
            judgementUntil = SystemClock.elapsedRealtime() + 220L
            return
        }

        candidate.judged = true
        candidate.hitSuccessfully = true
        if (candidate.sustainMs > 0L) {
            activeSustains.add(
                ActiveSustain(
                    candidate.lane,
                    candidate.hitAtMs + candidate.sustainMs,
                    elapsed
                )
            )
        }
        hits++
        combo++
        bestCombo = max(bestCombo, combo)
        val isPerfect = difference <= 72L
        if (isPerfect) {
            perfects++
            score += 1000
            judgementText = "PERFECT"
        } else {
            score += 550
            judgementText = "GOOD"
        }
        judgementUntil = SystemClock.elapsedRealtime() + 300L
    }

    private fun attemptStrum() {
        val held = heldLanes.indices.filter { heldLanes[it] }
        if (held.isNotEmpty()) {
            held.forEach { lane ->
                val now = (SystemClock.elapsedRealtime() - startElapsed).coerceAtLeast(0L)
                val candidate = notes.asSequence()
                    .filter { !it.judged && it.lane == lane }
                    .minByOrNull { abs(it.hitAtMs - now) }
                if (candidate != null) attemptHit(lane)
            }
            return
        }

        val elapsed = (SystemClock.elapsedRealtime() - startElapsed).coerceAtLeast(0L)
        val candidate = notes
            .asSequence()
            .filter { !it.judged }
            .minByOrNull { abs(it.hitAtMs - elapsed) }

        if (candidate != null && abs(candidate.hitAtMs - elapsed) <= HIT_WINDOW_MS) {
            attemptHit(candidate.lane)
        }
    }

    private fun changeDifficulty(direction: Int) {
        val all = listOf("Easy", "Medium", "Hard", "Expert")
        val available = importedChart?.notesByDifficulty?.keys?.toList()
            ?.let { keys -> all.filter { it in keys } }
            ?.takeIf { it.isNotEmpty() } ?: all
        val current = available.indexOf(selectedDifficulty).coerceAtLeast(0)
        selectedDifficulty = available[(current + direction + available.size) % available.size]
        invalidate()
    }

    private fun changeSyncOffset(delta: Int) {
        syncOffsetMs = (syncOffsetMs + delta).coerceIn(-500, 500)
        preferences.edit().putInt("sync_offset_ms", syncOffsetMs).apply()
        invalidate()
    }

    private fun touchMenu(x: Float, y: Float) {
        when (screen) {
            GameScreen.MENU -> {
                if (y in 150f..278f && x in 140f..480f) {
                    layout = ControlLayout.PS_PADS
                } else if (y in 150f..278f && x in 480f..830f) {
                    layout = ControlLayout.FRET_KEYS
                } else if (y in 286f..323f) {
                    if (x < 480f) changeDifficulty(-1) else changeDifficulty(1)
                } else if (y in 325f..401f && x in 110f..375f) {
                    onImportMidiRequested?.invoke()
                } else if (y in 325f..401f && x in 375f..635f) {
                    onImportAudioRequested?.invoke()
                } else if (y in 325f..401f && x in 635f..850f) {
                    startGame()
                } else if (y in 450f..502f && x in 300f..465f) {
                    changeSyncOffset(-SYNC_STEP_MS)
                } else if (y in 450f..502f && x in 495f..660f) {
                    changeSyncOffset(SYNC_STEP_MS)
                }
                invalidate()
            }
            GameScreen.RESULTS -> {
                screen = GameScreen.MENU
                invalidate()
            }
            GameScreen.PLAYING -> Unit
        }
    }

    private fun handleGameTouch(x: Float, y: Float, down: Boolean) {
        if (screen != GameScreen.PLAYING || y < 430f) return

        if (x in 250f..710f) {
            val lane = ((x - BOARD_LEFT) / LANE_WIDTH).toInt().coerceIn(0, 4)
            heldLanes[lane] = down
        } else if (x in 765f..890f && down) {
            attemptStrum()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val scale = min(width / VIEW_W, height / VIEW_H)
        if (scale <= 0f) return true
        val offsetX = (width - VIEW_W * scale) / 2f
        val offsetY = (height - VIEW_H * scale) / 2f
        val x = (event.x - offsetX) / scale
        val y = (event.y - offsetY) / scale

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (screen == GameScreen.PLAYING) handleGameTouch(x, y, true)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (screen == GameScreen.PLAYING) {
                    val index = event.actionIndex
                    val px = (event.getX(index) - offsetX) / scale
                    val py = (event.getY(index) - offsetY) / scale
                    handleGameTouch(px, py, true)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (screen == GameScreen.PLAYING) handleGameTouch(x, y, false)
                else touchMenu(x, y)
                return true
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val index = event.actionIndex
                val px = (event.getX(index) - offsetX) / scale
                val py = (event.getY(index) - offsetY) / scale
                if (screen == GameScreen.PLAYING) handleGameTouch(px, py, false)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                heldLanes.fill(false)
                return true
            }
        }
        return true
    }

    fun stopForBackground() {
        demoAudio.stop()
        importedAudio.stop()
        if (screen == GameScreen.PLAYING) {
            screen = GameScreen.MENU
            heldLanes.fill(false)
            activeSustains.clear()
            invalidate()
        }
    }

    fun dispose() {
        demoAudio.stop()
        importedAudio.release()
    }
}
