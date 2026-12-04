package com.example.dynamicisland

import android.app.*
import android.content.*
import android.graphics.Color
import android.graphics.Rect
import android.os.*
import android.provider.Settings
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean

class DynamicIslandService : Service() {
    companion object { var instance: DynamicIslandService? = null }
    private lateinit var wm: WindowManager
    private lateinit var root: FrameLayout
    private lateinit var island: IslandOverlayView
    private lateinit var manager: IslandStateManager
    private lateinit var media: MediaSessionMonitor
    private lateinit var haptic: HapticFeedbackHelper
    private val started = AtomicBoolean(false)
    private val notifications = mutableMapOf<String,String>()
    private var replyEdit: EditText? = null
    private var pendingReplyAction: Notification.Action? = null
    private var receiverRegistered = false
    private var expandedWindow = false
    private var timerEndAt = 0L
    private var timerRemainingMs = 0L
    private var timerPaused = false
    private val timerHandler = Handler(Looper.getMainLooper())
    private var timerRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate(); instance=this; haptic=HapticFeedbackHelper(this); wm=getSystemService(WindowManager::class.java); manager=IslandStateManager{p,s->runOnMain{island.setState(p,s); updateReplyInput(p)}}; media=MediaSessionMonitor(this){e->if(e!=null)manager.publish("media",e) else manager.remove("media")};
        createChannel(); startForeground(44, buildNotification()); buildOverlay(); registerReceiver(); media.start(); started.set(true)
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int { intent?.let{ if(it.action=="SYSTEM_EVENT") SystemStateReceiver.event(this,it)?.let{e->manager.publish("system",e)} }; return START_STICKY }
    override fun onBind(intent:Intent?)=null
    override fun onDestroy(){if(receiverRegistered)try{unregisterReceiver(receiver)}catch(_:Exception){};cancelTimer();media.stop();removeReplyInput();removeOverlay();instance=null;started.set(false);super.onDestroy()}

    private val receiver=object:BroadcastReceiver(){override fun onReceive(c:Context,i:Intent){SystemStateReceiver.event(c,i)?.let{manager.publish("system",it)}}}
    private fun registerReceiver(){
        val filter=IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(android.media.AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        val sticky = if(Build.VERSION.SDK_INT>=33) registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED) else registerReceiver(receiver,filter)
        receiverRegistered=true
        sticky?.let { SystemStateReceiver.event(this,it)?.let { event -> manager.publish("system",event) } }
    }

    private fun buildOverlay(){
        root=FrameLayout(this).apply { setBackgroundColor(Color.TRANSPARENT); clipChildren=false; clipToPadding=false }
        island=IslandOverlayView(this).apply { onReplyRequested={ showReplyInput() }; onTimerAction={ pause -> if(pause) toggleTimerPause() else cancelTimer() }; onWindowExpansionChanged={ expanded -> runOnMain { resizeOverlay(expanded) } } }
        root.addView(island,FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT))
        val lp=WindowManager.LayoutParams(
            dp(160),dp(52),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT
        )
        lp.gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL
        wm.addView(root,lp)
        applyCalibration()
    }
    private fun updateReplyInput(event:IslandEvent){
        pendingReplyAction=event.replyAction
        if(event.mode!=IslandMode.MESSAGE||event.replyAction==null) removeReplyInput()
    }
    private fun showReplyInput(){
        val action=pendingReplyAction ?: return
        if(replyEdit==null){
            replyEdit=EditText(this).apply {
                hint="Reply…";setSingleLine(true);imeOptions=EditorInfo.IME_ACTION_SEND
                setTextColor(Color.WHITE);setHintTextColor(0xFF777777.toInt())
                setBackgroundColor(0xFF202020.toInt());setPadding(dp(14),0,dp(14),0)
                setOnEditorActionListener{_,actionId,_->
                    if(actionId==EditorInfo.IME_ACTION_SEND){sendReply();true}else false
                }
            }
            root.addView(replyEdit,FrameLayout.LayoutParams(dp(300),dp(44)).apply{
                gravity=Gravity.TOP or Gravity.CENTER_HORIZONTAL;topMargin=dp(235)
            })
        }
        val params=wmParams()
        params.flags=params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        wm.updateViewLayout(root,params)
        replyEdit?.requestFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(replyEdit,InputMethodManager.SHOW_IMPLICIT)
    }
    private fun removeReplyInput(){
        replyEdit?.let{(getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(it.windowToken,0);if(::root.isInitialized)root.removeView(it)}
        replyEdit=null
        if(::root.isInitialized&&root.isAttachedToWindow){
            val params=wmParams();params.flags=params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            wm.updateViewLayout(root,params)
        }
    }
    private fun sendReply(){
        val action=pendingReplyAction ?: return
        val message=replyEdit?.text?.toString().orEmpty()
        val inputs=action.remoteInputs ?: return
        if(message.isBlank())return
        val intent=Intent();val results=Bundle()
        inputs.forEach{results.putCharSequence(it.resultKey,message)}
        android.app.RemoteInput.addResultsToIntent(inputs,intent,results)
        try{action.actionIntent.send(this,0,intent);removeReplyInput()}catch(_:PendingIntent.CanceledException){removeReplyInput()}
    }
    private fun wmParams()=root.layoutParams as WindowManager.LayoutParams

    fun applyCalibration(){
        if(!::root.isInitialized||!root.isAttachedToWindow)return
        val prefs=getSharedPreferences("calibration",MODE_PRIVATE)
        island.configure(prefs.getInt("w",100)/100f,prefs.getInt("h",100)/100f,prefs.getInt("radius",28))
        resizeOverlay(expandedWindow)
    }

    private fun resizeOverlay(expanded:Boolean){
        if(!::root.isInitialized||!root.isAttachedToWindow)return
        expandedWindow=expanded
        val prefs=getSharedPreferences("calibration",MODE_PRIVATE)
        val params=wmParams()
        params.width=if(expanded) minOf(resources.displayMetrics.widthPixels,dp(390)) else dp(160)
        params.height=if(expanded) dp(330) else dp(52)
        params.x=dp(prefs.getInt("x",0))
        params.y=dp(prefs.getInt("y",0))
        wm.updateViewLayout(root,params)
    }
    private fun removeOverlay(){if(::root.isInitialized&&root.isAttachedToWindow)try{wm.removeView(root)}catch(_:Exception){}}
    private fun runOnMain(block:()->Unit){if(Looper.myLooper()==Looper.getMainLooper())block()else Handler(Looper.getMainLooper()).post(block)}
    private fun dp(v:Int)= (v*resources.displayMetrics.density).toInt()
    private fun createChannel(){if(Build.VERSION.SDK_INT>=26)getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("dynamic_island","Dynamic Island",NotificationManager.IMPORTANCE_LOW))}
    private fun buildNotification()=NotificationCompat.Builder(this,"dynamic_island").setSmallIcon(R.drawable.ic_stat_island).setContentTitle("Dynamic Island active").setContentText("Overlay is running").setOngoing(true).setCategory(NotificationCompat.CATEGORY_SERVICE).build()

    fun publishNotification(key:String,event:IslandEvent){notifications[key]=key;manager.publish("notification:$key",event)}
    fun removeNotification(key:String){manager.remove("notification:$key")}
    fun showTest(event:IslandEvent){manager.publish("test",event)}
    fun showTimer(){
        cancelTimer()
        timerRemainingMs=60_000L
        timerEndAt=System.currentTimeMillis()+timerRemainingMs
        timerPaused=false
        scheduleTimerTick()
    }

    fun toggleTimerPause(){
        if(timerEndAt==0L)return
        if(timerPaused){
            timerEndAt=System.currentTimeMillis()+timerRemainingMs
            timerPaused=false
            scheduleTimerTick()
        }else{
            timerRemainingMs=(timerEndAt-System.currentTimeMillis()).coerceAtLeast(0L)
            timerPaused=true
            timerRunnable?.let(timerHandler::removeCallbacks)
            timerRunnable=null
            publishTimerEvent(timerRemainingMs)
        }
    }

    fun cancelTimer(){
        timerRunnable?.let(timerHandler::removeCallbacks)
        timerRunnable=null
        timerEndAt=0L
        timerRemainingMs=0L
        timerPaused=false
        if(::manager.isInitialized)manager.remove("timer")
    }

    private fun scheduleTimerTick(){
        timerRunnable?.let(timerHandler::removeCallbacks)
        val task=object:Runnable{
            override fun run(){
                val remaining=(timerEndAt-System.currentTimeMillis()).coerceAtLeast(0L)
                timerRemainingMs=remaining
                if(remaining<=0L){cancelTimer();return}
                publishTimerEvent(remaining)
                if(!timerPaused)timerHandler.postDelayed(this,250L)
            }
        }
        timerRunnable=task
        timerHandler.post(task)
    }

    private fun publishTimerEvent(remaining:Long){
        val seconds=(remaining/1000L).coerceAtLeast(0L)
        manager.publish("timer",IslandEvent(
            mode=IslandMode.TIMER,
            title=String.format("%02d:%02d",seconds/60L,seconds%60L),
            subtitle=if(timerPaused)"Paused" else "Timer",
            progress=(1f-remaining/60_000f).coerceIn(0f,1f),
            accent=0xFFFF9F0A.toInt(),
            timerPaused=timerPaused
        ))
    }
}
