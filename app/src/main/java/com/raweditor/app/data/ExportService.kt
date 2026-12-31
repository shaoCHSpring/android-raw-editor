package com.raweditor.app.data

import android.app.*
import android.content.*
import android.os.IBinder
import android.net.Uri
import com.raweditor.app.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** 仅由可见界面启动。任务在服务作用域执行，切到其他应用后继续。 */
class ExportService:Service() {
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private val manager get()=getSystemService(NotificationManager::class.java)
    private var lastNotice=0L
    companion object {
        private const val CHANNEL="raw_exports"
        private const val ID=251
        val shares=Channel<ArrayList<Uri>>(Channel.UNLIMITED)
        private var pending:(suspend ExportService.()->Unit)?=null
        private var active=false
        fun launch(context:Context,failed:()->Unit,block:suspend ExportService.()->Unit) {
            if(active || pending!=null) { failed();return }
            pending=block
            try { context.startForegroundService(Intent(context,ExportService::class.java)) }
            catch(e:Exception) { pending=null; failed() }
        }
    }
    override fun onBind(intent:Intent?):IBinder?=null
    private fun notification(text:String,done:Int,total:Int):Notification {
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if(total>0) "RAW 编辑器 · 正在导出" else "RAW 编辑器")
            .setContentText(text).setContentIntent(open).setOnlyAlertOnce(true)
            .setAutoCancel(total==0).setOngoing(total>0)
            .setProgress(total,done,total==1).build()
    }
    fun progress(done:Int,total:Int) {
        val now=android.os.SystemClock.elapsedRealtime()
        if(done!=0 && now-lastNotice<400) return
        lastNotice=now
        runCatching { manager.notify(ID,notification("正在处理第 ${done+1} / $total 张",done,total)) }
    }
    var result="导出未完成"
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"照片导出",NotificationManager.IMPORTANCE_LOW))
        startForeground(ID,notification("准备导出",0,1))
        val task=pending
        pending=null
        if(task==null){stopSelf(startId);return START_NOT_STICKY}
        active=true
        scope.launch {
            try { task() }
            finally {
                active=false
                stopForeground(STOP_FOREGROUND_REMOVE)
                runCatching { manager.notify(ID+1,notification(result,0,0)) }
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }
    override fun onDestroy(){ scope.cancel();super.onDestroy() }
}
