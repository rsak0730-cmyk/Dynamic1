package com.example.dynamicisland

import android.Manifest
import android.app.*
import android.content.*
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.Locale

class MainActivity : AppCompatActivity() {
    private val prefs by lazy { getSharedPreferences("calibration", MODE_PRIVATE) }
    private lateinit var status: TextView
    private lateinit var container: LinearLayout
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refreshStatus() }

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); buildUi(); refreshStatus() }
    override fun onResume(){super.onResume();refreshStatus()}

    private fun buildUi(){
        container=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(24),dp(20),dp(30));setBackgroundColor(Color.BLACK)}
        val scroll=ScrollView(this).apply{addView(container)};setContentView(scroll)
        text("Dynamic Island",28f,true);text("Android system overlay • calibration + test deck",14f,false,0xFF9E9E9E.toInt())
        status=TextView(this).apply{setTextColor(Color.WHITE);setPadding(0,dp(16),0,dp(10));setTextSize(14f)};container.addView(status)
        button("1 · Allow display over other apps"){if(!Settings.canDrawOverlays(this))startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))else startOverlay()}
        button("2 · Allow notification access"){startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))}
        button("3 · Ignore battery optimizations"){if(Build.VERSION.SDK_INT>=23)startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:$packageName")))}
        button("Start / restart Dynamic Island"){startOverlay()}
        text("Live notch calibration",20f,true);slider("X offset",-100,100,prefs.getInt("x",0)){prefs.edit().putInt("x",it).apply();DynamicIslandService.instance?.applyCalibration()};slider("Y offset",0,120,prefs.getInt("y",0)){prefs.edit().putInt("y",it).apply();DynamicIslandService.instance?.applyCalibration()};slider("Width scale",80,140,prefs.getInt("w",100)){prefs.edit().putInt("w",it).apply();DynamicIslandService.instance?.applyCalibration()};slider("Height scale",80,150,prefs.getInt("h",100)){prefs.edit().putInt("h",it).apply();DynamicIslandService.instance?.applyCalibration()};slider("Curvature",10,60,prefs.getInt("radius",28)){prefs.edit().putInt("radius",it).apply();DynamicIslandService.instance?.applyCalibration()}
        text("Test deck",20f,true)
        button("Music"){withService { it.showTest(IslandEvent(IslandMode.MEDIA,"Midnight Drive","Demo Artist",progress=.42f,accent=0xFF8E7CFF.toInt())) }}
        button("Incoming Call"){withService { it.showTest(IslandEvent(IslandMode.CALL,"Alex","Incoming call",accent=0xFF30D158.toInt())) }}
        button("60-second Timer"){withService { it.showTimer() }}
        button("Battery 100% / Charging"){withService { it.showTest(IslandEvent(IslandMode.BATTERY,"100%","Charging",progress=1f,accent=0xFF30D158.toInt())) }}
        button("WhatsApp-style Message"){withService { it.showTest(IslandEvent(IslandMode.MESSAGE,"Jamie","WhatsApp","Hey! This is a Dynamic Island test message.",accent=0xFF30D158.toInt())) }}
        button("Split: Music + Timer"){withService { it.showTest(IslandEvent(IslandMode.MEDIA,"Midnight Drive","Demo Artist",progress=.55f,accent=0xFF8E7CFF.toInt(),secondary=IslandEvent(IslandMode.TIMER,"00:42"))) }}
        button("Clear test state"){withService { it.showTest(IslandEvent(IslandMode.IDLE)) }}
        text("Cutout",20f,true);val cutout=window.decorView.rootWindowInsets?.displayCutout; text(if(cutout==null)"No display cutout reported by this device." else "Display cutout detected: ${cutout.boundingRects.size} region(s). Overlay uses centered calibration by default.",13f,false,0xFFAAAAAA.toInt())
    }
    private fun startOverlay(){
        if(!Settings.canDrawOverlays(this)){
            Toast.makeText(this,"Overlay permission is required",Toast.LENGTH_SHORT).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))
            return
        }
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val intent=Intent(this,DynamicIslandService::class.java)
        if(Build.VERSION.SDK_INT>=26)ContextCompat.startForegroundService(this,intent)else startService(intent)
        Toast.makeText(this,"Dynamic Island started",Toast.LENGTH_SHORT).show()
    }
    private fun withService(action:(DynamicIslandService)->Unit){
        val current=DynamicIslandService.instance
        if(current!=null){action(current);return}
        startOverlay()
        Handler(Looper.getMainLooper()).postDelayed({DynamicIslandService.instance?.let(action)},500)
    }
    private fun refreshStatus(){val overlay=Settings.canDrawOverlays(this);val listener=android.provider.Settings.Secure.getString(contentResolver,"enabled_notification_listeners")?.contains(packageName)==true;status.text="Overlay: ${if(overlay)"ON" else "OFF"}   Notifications: ${if(listener)"ON" else "OFF"}"}
    private fun text(s:String,size:Float,bold:Boolean,color:Int=Color.WHITE){container.addView(TextView(this).apply{text=s;textSize=size;setTextColor(color);typeface=if(bold)android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT;setPadding(0,dp(12),0,dp(4))})}
    private fun button(label:String,on:()->Unit){container.addView(Button(this).apply{text=label;setOnClickListener{on()};isAllCaps=false})}
    private fun slider(label:String,min:Int,max:Int,value:Int,on:(Int)->Unit){
        val valueLabel=TextView(this).apply{text="$label: $value";textSize=14f;setTextColor(0xFFBBBBBB.toInt());setPadding(0,dp(12),0,dp(4))}
        container.addView(valueLabel)
        val bar=SeekBar(this).apply{
            this.max=max-min;progress=(value-min).coerceIn(0,this.max)
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onProgressChanged(s:SeekBar?,p:Int,fromUser:Boolean){
                    val v=p+min;valueLabel.text="$label: $v"
                    if(fromUser)on(v)
                }
                override fun onStartTrackingTouch(s:SeekBar?){}
                override fun onStopTrackingTouch(s:SeekBar?){}
            })
        }
        container.addView(bar)
    }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
}
