package com.ikhwan.fretflow

import android.app.Activity
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.WindowManager
import android.widget.Toast

class MainActivity : Activity() {
    companion object {
        private const val REQUEST_MIDI = 4101
        private const val REQUEST_AUDIO = 4102
    }

    private lateinit var gameView: FretGameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        gameView = FretGameView(this).apply {
            onImportMidiRequested = { openMidiPicker() }
            onImportAudioRequested = { openAudioPicker() }
        }
        setContentView(gameView)
        hideSystemUi()
    }

    private fun openMidiPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "audio/midi",
                "audio/x-midi",
                "application/octet-stream"
            ))
        }
        startActivityForResult(intent, REQUEST_MIDI)
    }

    private fun openAudioPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "audio/*",
                "application/octet-stream"
            ))
        }
        startActivityForResult(intent, REQUEST_AUDIO)
    }

    @Deprecated("Using the document picker keeps compatibility with the current minSdk.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return

        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some document providers return a temporary-only grant.
        }

        val displayName = queryDisplayName(uri) ?: "Imported GH2 file"

        when (requestCode) {
            REQUEST_MIDI -> {
                try {
                    val input = contentResolver.openInputStream(uri)
                        ?: throw IllegalStateException("File MIDI tidak dapat dibuka.")
                    gameView.loadGh2Chart(input, displayName)
                    Toast.makeText(this, "Chart berhasil dimuat: $displayName", Toast.LENGTH_LONG).show()
                } catch (error: Exception) {
                    Toast.makeText(this, error.message ?: "Gagal membaca chart MIDI.", Toast.LENGTH_LONG).show()
                }
            }

            REQUEST_AUDIO -> {
                try {
                    if (displayName.endsWith(".vgs", ignoreCase = true)) {
                        val input = contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("File VGS tidak dapat dibuka.")
                        gameView.loadVgsAudio(input, displayName) { result ->
                            result.onSuccess { decoded ->
                                Toast.makeText(
                                    this,
                                    "VGS siap: ${decoded.sourceChannels} channel, ${decoded.sampleRate} Hz",
                                    Toast.LENGTH_LONG
                                ).show()
                            }.onFailure { error ->
                                Toast.makeText(
                                    this,
                                    error.message ?: "Gagal decode VGS.",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                        Toast.makeText(this, "Sedang membaca VGS...", Toast.LENGTH_SHORT).show()
                    } else {
                        gameView.loadAudio(uri)
                        Toast.makeText(this, "Audio dipilih: $displayName", Toast.LENGTH_LONG).show()
                    }
                } catch (error: Exception) {
                    Toast.makeText(this, error.message ?: "Gagal membuka audio.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        var cursor: Cursor? = null
        return try {
            cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                cursor.getString(cursor.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            cursor?.close()
        }
    }

    private fun hideSystemUi() {
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }

    override fun onPause() {
        if (::gameView.isInitialized) gameView.stopForBackground()
        super.onPause()
    }

    override fun onDestroy() {
        if (::gameView.isInitialized) gameView.dispose()
        super.onDestroy()
    }
}
