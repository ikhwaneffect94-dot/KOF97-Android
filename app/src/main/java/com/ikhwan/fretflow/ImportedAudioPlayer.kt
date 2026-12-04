package com.ikhwan.fretflow

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.io.File

class ImportedAudioPlayer(private val context: Context) {
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var prepared = false
    private var waitingForPrepared = false
    private var scheduledStart: Runnable? = null
    private var managedCacheFile: File? = null

    fun load(uri: Uri) {
        release()
        val next = createPlayer()
        next.setDataSource(context, uri)
        next.prepareAsync()
    }

    fun loadFile(file: File) {
        release()
        managedCacheFile = file
        val next = createPlayer()
        next.setDataSource(file.absolutePath)
        next.prepareAsync()
    }

    private fun createPlayer(): MediaPlayer {
        val next = MediaPlayer()
        player = next
        prepared = false
        waitingForPrepared = false

        next.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        next.setOnPreparedListener {
            if (player !== it) return@setOnPreparedListener
            prepared = true
            if (waitingForPrepared) {
                waitingForPrepared = false
                startNow(it)
            }
        }
        next.setOnCompletionListener {
            waitingForPrepared = false
        }
        next.setOnErrorListener { _, _, _ ->
            prepared = false
            waitingForPrepared = false
            true
        }
        return next
    }

    fun start(delayMs: Long = 0L) {
        stopScheduledStart()
        val task = Runnable {
            val current = player ?: return@Runnable
            if (prepared) {
                startNow(current)
            } else {
                waitingForPrepared = true
            }
        }
        scheduledStart = task
        handler.postDelayed(task, delayMs.coerceAtLeast(0L))
    }

    private fun startNow(current: MediaPlayer) {
        try {
            current.seekTo(0)
            current.start()
        } catch (_: IllegalStateException) {
            // The player may have been released while preparing.
        }
    }

    private fun stopScheduledStart() {
        scheduledStart?.let { handler.removeCallbacks(it) }
        scheduledStart = null
    }

    fun stop() {
        stopScheduledStart()
        waitingForPrepared = false
        val current = player ?: return
        if (!prepared) return
        try {
            if (current.isPlaying) current.pause()
            current.seekTo(0)
        } catch (_: IllegalStateException) {
            // Ignore a player that has just been released.
        }
    }

    fun release() {
        stopScheduledStart()
        waitingForPrepared = false
        prepared = false
        val old = player
        player = null
        try {
            old?.reset()
        } catch (_: IllegalStateException) {
        } finally {
            old?.release()
        }
        managedCacheFile?.let { file ->
            try {
                file.delete()
            } catch (_: SecurityException) {
            }
        }
        managedCacheFile = null
    }
}
