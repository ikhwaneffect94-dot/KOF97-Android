package com.ikhwan.fretflow

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri

class ImportedAudioPlayer(private val context: Context) {
    private var player: MediaPlayer? = null
    private var prepared = false
    private var pendingStart = false

    fun load(uri: Uri) {
        release()
        val next = MediaPlayer()
        player = next
        prepared = false
        pendingStart = false

        next.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        next.setOnPreparedListener {
            prepared = true
            if (pendingStart) {
                pendingStart = false
                try {
                    it.seekTo(0)
                    it.start()
                } catch (_: IllegalStateException) {
                    // The player may have been released while preparing.
                }
            }
        }
        next.setOnCompletionListener {
            pendingStart = false
        }
        next.setOnErrorListener { _, _, _ ->
            prepared = false
            pendingStart = false
            true
        }
        next.setDataSource(context, uri)
        next.prepareAsync()
    }

    fun start() {
        val current = player ?: return
        if (prepared) {
            try {
                current.seekTo(0)
                current.start()
            } catch (_: IllegalStateException) {
                // Ignore a player that has just been released.
            }
        } else {
            pendingStart = true
        }
    }

    fun stop() {
        pendingStart = false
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
        pendingStart = false
        prepared = false
        val old = player
        player = null
        try {
            old?.reset()
        } catch (_: IllegalStateException) {
        } finally {
            old?.release()
        }
    }
}
