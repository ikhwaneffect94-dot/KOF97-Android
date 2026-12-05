package com.ikhwan.fretflow

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.kira3.ametrine.emucore.EmulatorCore
import com.kira3.ametrine.emucore.PadButton
import com.kira3.ametrine.emucore.PadStick
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

class GH2EmulationActivity : Activity(), SurfaceHolder.Callback {
    companion object {
        const val EXTRA_GAME_URI="game_uri"
        const val EXTRA_BIOS_NAME="bios_name"
        const val EXTRA_LAYOUT="control_layout"
    }
    private lateinit var core:EmulatorCore
    private lateinit var surfaceView:SurfaceView
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
    private val surfaceReady=CompletableDeferred<Unit>()
    private val nativeReady=AtomicBoolean(false)
    private var surfaceCreated=false
    private var surfaceChanged=false
    @Volatile private var destroyed=false
    private var gameUri=""
    private var biosName=""
    private var layout="FRET"

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemUi()
        gameUri=intent.getStringExtra(EXTRA_GAME_URI) ?: run { finish(); return }
        biosName=intent.getStringExtra(EXTRA_BIOS_NAME) ?: run { finish(); return }
        layout=intent.getStringExtra(EXTRA_LAYOUT) ?: "FRET"
        core=Ps2Runtime.core(this)

        val root=FrameLayout(this)
        surfaceView=SurfaceView(this).apply { setZOrderMediaOverlay(true); holder.addCallback(this@GH2EmulationActivity) }
        root.addView(surfaceView,FrameLayout.LayoutParams(-1,-1))
        root.addView(GH2TouchOverlay(this,core,layout),FrameLayout.LayoutParams(-1,-1))
        val status=TextView(this).apply {
            text="Menyiapkan emulator PS2..."; setTextColor(Color.WHITE); textSize=12f; gravity=Gravity.CENTER
            setPadding(dp(10),dp(5),dp(10),dp(5)); setBackgroundColor(0x99070B16.toInt())
        }
        root.addView(status,FrameLayout.LayoutParams(-2,dp(34),Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin=dp(6) })
        root.addView(TextView(this).apply {
            text="KELUAR"; setTextColor(Color.WHITE); textSize=12f; gravity=Gravity.CENTER
            setPadding(dp(12),dp(8),dp(12),dp(8)); setBackgroundColor(0x99070B16.toInt())
            setOnClickListener { core.shutdown(); finish() }
        },FrameLayout.LayoutParams(-2,dp(36),Gravity.TOP or Gravity.END).apply { topMargin=dp(6); marginEnd=dp(8) })
        setContentView(root)
        startEmulation(status)
    }

    private fun startEmulation(status:TextView) {
        scope.launch {
            try {
                status.text="Memuat core native ARMSX2..."
                core.initialize()
                core.setBios(biosName); core.commitSettings()
                nativeReady.set(true)
                if(surfaceCreated && surfaceView.holder.surface.isValid) {
                    core.onSurfaceCreated()
                    if(surfaceChanged) {
                        val f=surfaceView.holder.surfaceFrame
                        core.onSurfaceChanged(surfaceView.holder.surface,f.width(),f.height())
                    }
                }
                surfaceReady.await()
                if(destroyed) return@launch
                status.text="Booting Guitar Hero II..."
                val error=withContext(Dispatchers.IO) { core.runVm(gameUri) }
                if(!destroyed && !error.isNullOrBlank()) {
                    Toast.makeText(this@GH2EmulationActivity,"PS2 boot gagal: $error",Toast.LENGTH_LONG).show()
                    finish()
                }
            } catch(e:Exception) {
                if(!destroyed) {
                    Toast.makeText(this@GH2EmulationActivity,e.message ?: "Emulator PS2 gagal dijalankan.",Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        }
    }

    override fun surfaceCreated(holder:SurfaceHolder) { surfaceCreated=true; if(nativeReady.get()) core.onSurfaceCreated() }
    override fun surfaceChanged(holder:SurfaceHolder,format:Int,width:Int,height:Int) {
        surfaceChanged=true
        if(nativeReady.get()) core.onSurfaceChanged(holder.surface,width,height)
        if(!surfaceReady.isCompleted) surfaceReady.complete(Unit)
    }
    override fun surfaceDestroyed(holder:SurfaceHolder) {
        surfaceCreated=false; surfaceChanged=false
        if(nativeReady.get()) core.onSurfaceDestroyed()
    }
    override fun onPause() { if(::core.isInitialized && core.hasActiveVm) core.pause(); super.onPause() }
    override fun onResume() { super.onResume(); hideSystemUi(); if(::core.isInitialized && core.hasActiveVm) core.resume() }
    @Deprecated("Use system back dispatcher")
    override fun onBackPressed() { if(::core.isInitialized) core.shutdown(); finish(); super.onBackPressed() }
    override fun onWindowFocusChanged(hasFocus:Boolean) { super.onWindowFocusChanged(hasFocus); if(hasFocus) hideSystemUi() }
    override fun onDestroy() {
        destroyed=true
        if(::core.isInitialized) core.shutdown()
        if(!surfaceReady.isCompleted) surfaceReady.completeExceptionally(IllegalStateException("Activity closed"))
        scope.cancel()
        super.onDestroy()
    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }
}

private class GH2TouchOverlay(
    context:android.content.Context,
    private val core:EmulatorCore,
    private val layout:String
):View(context) {
    private sealed class Binding {
        data class Button(val value:PadButton):Binding()
        data class Stick(val value:PadStick):Binding()
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val pointers=mutableMapOf<Int,Binding>()
    private val held=mutableMapOf<PadButton,Int>()
    private var lx=0f; private var ly=0f; private var rx=0f; private var ry=0f
    private val fretColors=intArrayOf(Color.rgb(40,225,95),Color.rgb(240,58,74),Color.rgb(249,205,42),Color.rgb(55,145,255),Color.rgb(255,143,45))
    private val fretButtons=arrayOf(PadButton.L2,PadButton.L1,PadButton.R1,PadButton.R2,PadButton.Cross)
    private val faceButtons=arrayOf(PadButton.Triangle,PadButton.Square,PadButton.Circle,PadButton.Cross)
    private val faceLabels=arrayOf("△","□","○","×")
    init { isFocusable=true; alpha=0.90f }

    override fun onDraw(c:Canvas) {
        super.onDraw(c)
        if(width<=0 || height<=0) return
        if(layout=="FRET") drawFret(c) else drawDual(c)
    }

    private fun drawFret(c:Canvas) {
        val w=width.toFloat(); val h=height.toFloat()
        drawStick(c,w*.12f,h*.80f,min(w,h)*.105f,lx,ly,"WHAMMY")
        chip(c,w*.80f,h*.08f,w*.89f,h*.17f,"SELECT",PadButton.Select)
        chip(c,w*.90f,h*.08f,w*.99f,h*.17f,"START",PadButton.Start)
        val left=w*.28f; val right=w*.84f; val gap=w*.012f
        val keyW=(right-left-gap*4)/5; val top=h*.58f; val bottom=h*.98f
        for(i in 0..4) {
            val x=left+i*(keyW+gap); val b=fretButtons[i]
            paint.color=if((held[b]?:0)>0) Color.WHITE else fretColors[i]
            paint.alpha=if((held[b]?:0)>0) 245 else 160
            c.drawRoundRect(RectF(x,top,x+keyW,bottom),24f,24f,paint)
            paint.alpha=255; paint.color=Color.WHITE; paint.textAlign=Paint.Align.CENTER
            paint.textSize=min(keyW*.42f,h*.09f); paint.typeface=Typeface.DEFAULT_BOLD
            c.drawText(arrayOf("G","R","Y","B","O")[i],x+keyW/2,(top+bottom)/2+paint.textSize*.34f,paint)
        }
        title(c,"GH II • FIVE-FRET CONTROLS")
    }

    private fun drawDual(c:Canvas) {
        val w=width.toFloat(); val h=height.toFloat()
        chip(c,w*.025f,h*.07f,w*.14f,h*.17f,"L2",PadButton.L2)
        chip(c,w*.15f,h*.07f,w*.265f,h*.17f,"L1",PadButton.L1)
        chip(c,w*.735f,h*.07f,w*.85f,h*.17f,"R1",PadButton.R1)
        chip(c,w*.86f,h*.07f,w*.975f,h*.17f,"R2",PadButton.R2)
        chip(c,w*.44f,h*.07f,w*.54f,h*.15f,"SELECT",PadButton.Select)
        chip(c,w*.55f,h*.07f,w*.65f,h*.15f,"START",PadButton.Start)
        drawStick(c,w*.16f,h*.76f,min(w,h)*.12f,lx,ly,"L ANALOG")
        drawStick(c,w*.57f,h*.82f,min(w,h)*.095f,rx,ry,"R ANALOG")
        val pos=arrayOf(w*.86f to h*.54f,w*.78f to h*.70f,w*.94f to h*.70f,w*.86f to h*.86f)
        val r=min(w,h)*.067f
        for(i in pos.indices) {
            val (x,y)=pos[i]; paint.color=if((held[faceButtons[i]]?:0)>0) Color.WHITE else intArrayOf(
                Color.rgb(55,168,115),Color.rgb(73,131,221),Color.rgb(220,90,111),Color.rgb(241,180,56))[i]
            paint.alpha=195; c.drawCircle(x,y,r,paint); paint.alpha=255
            paint.color=Color.WHITE; paint.textAlign=Paint.Align.CENTER; paint.textSize=r*1.05f
            paint.typeface=Typeface.DEFAULT_BOLD; c.drawText(faceLabels[i],x,y+paint.textSize*.36f,paint)
        }
        title(c,"DUALSHOCK 2 • TOUCH CONTROLS")
    }

    private fun drawStick(c:Canvas,cx:Float,cy:Float,r:Float,x:Float,y:Float,label:String) {
        paint.color=0x665D769C; c.drawCircle(cx,cy,r,paint)
        paint.color=0xCCB6C7E0.toInt(); paint.style=Paint.Style.STROKE; paint.strokeWidth=3f
        c.drawCircle(cx,cy,r,paint); paint.style=Paint.Style.FILL
        paint.color=Color.rgb(34,48,72); c.drawCircle(cx+x*r*.62f,cy+y*r*.62f,r*.43f,paint)
        paint.color=Color.WHITE; paint.textAlign=Paint.Align.CENTER; paint.textSize=12f*resources.displayMetrics.density
        paint.typeface=Typeface.DEFAULT_BOLD; c.drawText(label,cx,cy+r+paint.textSize*1.25f,paint)
    }
    private fun chip(c:Canvas,l:Float,t:Float,r:Float,b:Float,label:String,button:PadButton) {
        paint.color=if((held[button]?:0)>0) Color.rgb(245,192,73) else 0xBB21314D.toInt()
        c.drawRoundRect(RectF(l,t,r,b),12f,12f,paint); paint.color=Color.WHITE
        paint.textAlign=Paint.Align.CENTER; paint.textSize=12f*resources.displayMetrics.density
        paint.typeface=Typeface.DEFAULT_BOLD; c.drawText(label,(l+r)/2,(t+b)/2+paint.textSize*.34f,paint)
    }
    private fun title(c:Canvas,label:String) {
        paint.color=0xAA0A1326.toInt(); c.drawRoundRect(RectF(width*.36f,height*.015f,width*.64f,height*.07f),12f,12f,paint)
        paint.color=Color.WHITE; paint.textAlign=Paint.Align.CENTER; paint.textSize=11f*resources.displayMetrics.density
        paint.typeface=Typeface.DEFAULT_BOLD; c.drawText(label,width*.5f,height*.053f,paint)
    }

    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN -> {
                val i=e.actionIndex; update(e.getPointerId(i),e.getX(i),e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for(i in 0 until e.pointerCount) {
                val id=e.getPointerId(i); if(pointers.containsKey(id)) update(id,e.getX(i),e.getY(i))
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_POINTER_UP -> release(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        invalidate(); return true
    }

    private fun update(id:Int,x:Float,y:Float) {
        val old=pointers[id]
        if(old is Binding.Stick) { moveStick(old.value,x,y); return }
        val next=hit(x,y)
        if(old==next) return
        releaseBinding(old)
        if(next==null) pointers.remove(id) else {
            pointers[id]=next; pressBinding(next)
            if(next is Binding.Stick) moveStick(next.value,x,y)
        }
    }
    private fun hit(x:Float,y:Float):Binding? {
        val w=width.toFloat(); val h=height.toFloat()
        if(layout=="FRET") {
            if(dist(x,y,w*.12f,h*.80f)<=min(w,h)*.13f) return Binding.Stick(PadStick.Left)
            if(inside(x,y,w*.80f,h*.08f,w*.89f,h*.17f)) return Binding.Button(PadButton.Select)
            if(inside(x,y,w*.90f,h*.08f,w*.99f,h*.17f)) return Binding.Button(PadButton.Start)
            val l=w*.28f; val r=w*.84f; val gap=w*.012f; val kw=(r-l-gap*4)/5
            if(y>=h*.58f && y<=h*.98f && x>=l && x<=r) {
                val i=((x-l)/(kw+gap)).toInt().coerceIn(0,4)
                if(x<=l+i*(kw+gap)+kw) return Binding.Button(fretButtons[i])
            }
            return null
        }
        if(inside(x,y,w*.025f,h*.07f,w*.14f,h*.17f)) return Binding.Button(PadButton.L2)
        if(inside(x,y,w*.15f,h*.07f,w*.265f,h*.17f)) return Binding.Button(PadButton.L1)
        if(inside(x,y,w*.735f,h*.07f,w*.85f,h*.17f)) return Binding.Button(PadButton.R1)
        if(inside(x,y,w*.86f,h*.07f,w*.975f,h*.17f)) return Binding.Button(PadButton.R2)
        if(inside(x,y,w*.44f,h*.07f,w*.54f,h*.15f)) return Binding.Button(PadButton.Select)
        if(inside(x,y,w*.55f,h*.07f,w*.65f,h*.15f)) return Binding.Button(PadButton.Start)
        if(dist(x,y,w*.16f,h*.76f)<=min(w,h)*.14f) return Binding.Stick(PadStick.Left)
        if(dist(x,y,w*.57f,h*.82f)<=min(w,h)*.12f) return Binding.Stick(PadStick.Right)
        val pos=arrayOf(w*.86f to h*.54f,w*.78f to h*.70f,w*.94f to h*.70f,w*.86f to h*.86f)
        for(i in pos.indices) if(dist(x,y,pos[i].first,pos[i].second)<=min(w,h)*.075f) return Binding.Button(faceButtons[i])
        return null
    }
    private fun moveStick(stick:PadStick,x:Float,y:Float) {
        val w=width.toFloat(); val h=height.toFloat()
        val (cx,cy,r)=when(stick) {
            PadStick.Left -> if(layout=="FRET") Triple(w*.12f,h*.80f,min(w,h)*.13f) else Triple(w*.16f,h*.76f,min(w,h)*.14f)
            PadStick.Right -> Triple(w*.57f,h*.82f,min(w,h)*.12f)
        }
        val nx=((x-cx)/r).coerceIn(-1f,1f); val ny=((y-cy)/r).coerceIn(-1f,1f)
        if(stick==PadStick.Left) { lx=nx; ly=ny } else { rx=nx; ry=ny }
        core.setPadStick(0,stick,nx,ny)
    }
    private fun pressBinding(b:Binding?) {
        if(b is Binding.Button) {
            val n=held[b.value]?:0; held[b.value]=n+1
            if(n==0) core.setPadButton(0,b.value,true)
        }
    }
    private fun releaseBinding(b:Binding?) {
        when(b) {
            is Binding.Button -> {
                val n=(held[b.value]?:1)-1
                if(n<=0) { held.remove(b.value); core.setPadButton(0,b.value,false) } else held[b.value]=n
            }
            is Binding.Stick -> {
                if(b.value==PadStick.Left) { lx=0f; ly=0f } else { rx=0f; ry=0f }
                core.setPadStick(0,b.value,0f,0f)
            }
            null -> Unit
        }
    }
    private fun release(id:Int) { releaseBinding(pointers.remove(id)); invalidate() }
    private fun releaseAll() {
        pointers.keys.toList().forEach(::release)
        held.keys.toList().forEach { core.setPadButton(0,it,false) }; held.clear()
        core.setPadStick(0,PadStick.Left,0f,0f); core.setPadStick(0,PadStick.Right,0f,0f)
        lx=0f; ly=0f; rx=0f; ry=0f
    }
    private fun inside(x:Float,y:Float,l:Float,t:Float,r:Float,b:Float)=x>=l && x<=r && y>=t && y<=b
    private fun dist(x:Float,y:Float,cx:Float,cy:Float)=kotlin.math.sqrt((x-cx)*(x-cx)+(y-cy)*(y-cy))
}
