package com.ikhwan.fretflow

import android.app.Activity
import android.content.Intent
import android.database.Cursor
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.kira3.ametrine.emucore.EmulatorCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal object Ps2Runtime {
    @Volatile private var instance: EmulatorCore? = null
    @Synchronized fun core(activity: Activity): EmulatorCore {
        if (instance == null) instance = EmulatorCore(activity.applicationContext)
        return instance!!
    }
}

class MainActivity : Activity() {
    companion object {
        private const val PICK_ISO = 7101
        private const val PICK_BIOS = 7102
        private const val PREFS = "fretflow_ps2"
        private const val KEY_ISO_URI = "iso_uri"
        private const val KEY_ISO_NAME = "iso_name"
        private const val KEY_BIOS_NAME = "bios_name"
        private const val KEY_LAYOUT = "layout"
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs by lazy { getSharedPreferences(PREFS, MODE_PRIVATE) }
    private lateinit var status: TextView
    private lateinit var isoButton: Button
    private lateinit var biosButton: Button
    private lateinit var playButton: Button
    private var selectedLayout = "FRET"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()
        selectedLayout = prefs.getString(KEY_LAYOUT, "FRET") ?: "FRET"
        setContentView(buildScreen())
        refreshStatus()
    }

    private fun buildScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(18), dp(28), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(7,12,27), Color.rgb(20,29,51), Color.rgb(7,10,20)))
        }
        root.addView(TextView(this).apply {
            text = "GUITAR HERO II"
            setTextColor(Color.WHITE); textSize = 32f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(52)))
        root.addView(TextView(this).apply {
            text = "NATIVE PS2 • ARM64 EMULATOR"
            setTextColor(Color.rgb(160,184,222)); textSize = 13f; gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(28)))

        val fileRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        isoButton = actionButton("PILIH GAME ISO")
        biosButton = actionButton("PILIH BIOS PS2")
        fileRow.addView(isoButton, weightedParams()); fileRow.addView(space(dp(12)))
        fileRow.addView(biosButton, weightedParams())
        root.addView(fileRow, LinearLayout.LayoutParams(-1, dp(70)).apply { topMargin=dp(24); bottomMargin=dp(12) })
        isoButton.setOnClickListener { pickDocument(PICK_ISO, "Pilih image Guitar Hero II PS2") }
        biosButton.setOnClickListener { pickDocument(PICK_BIOS, "Pilih BIOS hasil dump PS2 milikmu") }

        root.addView(TextView(this).apply {
            text = "PILIH LAYOUT KONTROL"; setTextColor(Color.rgb(221,230,246))
            textSize=14f; typeface=Typeface.DEFAULT_BOLD; gravity=Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(30)).apply { topMargin=dp(6) })
        val layoutRow = LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER }
        val dual = actionButton("STIK PS2")
        val fret = actionButton("5 FRET GUITAR")
        layoutRow.addView(dual, weightedParams()); layoutRow.addView(space(dp(12))); layoutRow.addView(fret, weightedParams())
        root.addView(layoutRow, LinearLayout.LayoutParams(-1, dp(62)).apply { topMargin=dp(8) })
        dual.setOnClickListener { selectedLayout="DUAL"; prefs.edit().putString(KEY_LAYOUT, selectedLayout).apply(); refreshStatus() }
        fret.setOnClickListener { selectedLayout="FRET"; prefs.edit().putString(KEY_LAYOUT, selectedLayout).apply(); refreshStatus() }

        status = TextView(this).apply {
            setTextColor(Color.rgb(181,199,226)); textSize=14f; gravity=Gravity.CENTER
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(84)).apply { topMargin=dp(12) })
        playButton = actionButton("JALANKAN GUITAR HERO II").apply { textSize=18f }
        root.addView(playButton, LinearLayout.LayoutParams(-1, dp(66)).apply { topMargin=dp(10) })
        playButton.setOnClickListener { launchGame() }
        root.addView(TextView(this).apply {
            text="Gunakan ISO game dan BIOS PS2 milik sendiri. Tidak ada file game/BIOS yang disertakan."
            setTextColor(Color.rgb(125,145,176)); textSize=11f; gravity=Gravity.CENTER
        }, LinearLayout.LayoutParams(-1, dp(34)).apply { topMargin=dp(8) })
        return root
    }

    private fun refreshStatus() {
        if (!::status.isInitialized) return
        val iso=prefs.getString(KEY_ISO_NAME, null) ?: "Belum dipilih"
        val bios=prefs.getString(KEY_BIOS_NAME, null) ?: "Belum dipasang"
        status.text="GAME: $iso\nBIOS: $bios\nLAYOUT: "+if(selectedLayout=="FRET") "5 FRET (GH2)" else "DUALSHOCK 2"
        val ready=prefs.getString(KEY_ISO_URI,null)!=null && prefs.getString(KEY_BIOS_NAME,null)!=null
        playButton.isEnabled=ready; playButton.alpha=if(ready) 1f else 0.5f
        isoButton.text=if(prefs.getString(KEY_ISO_NAME,null)==null) "PILIH GAME ISO" else "GANTI GAME ISO"
        biosButton.text=if(prefs.getString(KEY_BIOS_NAME,null)==null) "PILIH BIOS PS2" else "GANTI BIOS PS2"
    }

    private fun pickDocument(request:Int, title:String) {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type="*/*"; putExtra(Intent.EXTRA_TITLE,title)
        }, request)
    }

    @Deprecated("Use Android document picker compatibility path")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(resultCode!=RESULT_OK) return
        val uri=data?.data ?: return
        try {
            val flags=(data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if(flags!=0) contentResolver.takePersistableUriPermission(uri,flags)
        } catch (_:Exception) {}
        when(requestCode) {
            PICK_ISO -> {
                val name=displayName(uri) ?: "game.iso"
                if(listOf(".iso",".bin",".chd",".cue").none { name.endsWith(it,true) }) {
                    Toast.makeText(this,"Pilih file ISO, BIN, CHD, atau CUE.",Toast.LENGTH_LONG).show(); return
                }
                prefs.edit().putString(KEY_ISO_URI,uri.toString()).putString(KEY_ISO_NAME,name).apply()
                refreshStatus()
            }
            PICK_BIOS -> installBios(uri)
        }
    }

    private fun installBios(uri:Uri) {
        status.text="Memeriksa BIOS PS2..."
        scope.launch {
            try {
                val core=Ps2Runtime.core(this@MainActivity)
                core.initialize()
                val metadata=withContext(Dispatchers.IO) { core.readBiosMetadata(uri) }
                    ?: throw IllegalArgumentException("File ini bukan BIOS PS2 yang valid.")
                val name=(displayName(uri) ?: "ps2-bios.bin").replace('/','_').replace('\\','_').take(80)
                val target=File(core.biosDir,name); val temporary=File(core.biosDir,"$name.importing")
                withContext(Dispatchers.IO) {
                    core.biosDir.mkdirs()
                    contentResolver.openInputStream(uri)?.use { input -> temporary.outputStream().use { input.copyTo(it) } }
                        ?: throw IllegalStateException("BIOS tidak dapat dibaca.")
                    if(!temporary.renameTo(target)) { temporary.delete(); throw IllegalStateException("Gagal menyimpan BIOS.") }
                }
                core.setBios(name); core.commitSettings()
                prefs.edit().putString(KEY_BIOS_NAME,name).apply()
                Toast.makeText(this@MainActivity,"BIOS valid: ${metadata.description} (${metadata.versionString})",Toast.LENGTH_LONG).show()
                refreshStatus()
            } catch(e:Exception) {
                status.text=e.message ?: "Gagal memasang BIOS."
                Toast.makeText(this@MainActivity,status.text,Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun launchGame() {
        val uri=prefs.getString(KEY_ISO_URI,null); val bios=prefs.getString(KEY_BIOS_NAME,null)
        if(uri==null || bios==null) { Toast.makeText(this,"Pilih ISO dan pasang BIOS terlebih dahulu.",Toast.LENGTH_LONG).show(); return }
        startActivity(Intent(this,GH2EmulationActivity::class.java).apply {
            putExtra(GH2EmulationActivity.EXTRA_GAME_URI,uri)
            putExtra(GH2EmulationActivity.EXTRA_BIOS_NAME,bios)
            putExtra(GH2EmulationActivity.EXTRA_LAYOUT,selectedLayout)
        })
    }

    private fun displayName(uri:Uri):String? {
        var cursor:Cursor?=null
        return try {
            cursor=contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)
            if(cursor!=null && cursor.moveToFirst()) cursor.getString(0) else null
        } catch(_:Exception) { null } finally { cursor?.close() }
    }
    private fun actionButton(label:String)=Button(this).apply {
        text=label; isAllCaps=false; textSize=15f; setTextColor(Color.WHITE)
        background=GradientDrawable().apply { cornerRadius=dp(12).toFloat(); setColor(Color.rgb(39,62,99)); setStroke(dp(1),Color.rgb(85,119,171)) }
    }
    private fun weightedParams()=LinearLayout.LayoutParams(0,-1,1f)
    private fun space(width:Int)=View(this).apply { layoutParams=LinearLayout.LayoutParams(width,1) }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }
    override fun onWindowFocusChanged(hasFocus:Boolean) { super.onWindowFocusChanged(hasFocus); if(hasFocus) hideSystemUi() }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
