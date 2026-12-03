package com.neuroprobability

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build

class SyncJob:JobService(){
    @Volatile private var stopped=false
    override fun onStartJob(params:JobParameters):Boolean{stopped=false;Thread{val s=ResearchStore(this);var retry=false;try{if(s.auto()){val r=s.online();if(!stopped&&(r.added>0||r.settled>0))notifyResult(this,r)}}catch(e:Exception){s.status("Sincronizare eșuată: ${e.message}");retry=true}finally{if(!stopped)jobFinished(params,retry)}}.start();return true}
    override fun onStopJob(params:JobParameters):Boolean{stopped=true;return true}
    companion object{
        private const val JOB=60050
        fun schedule(c:Context,enabled:Boolean){val js=c.getSystemService(JobScheduler::class.java)?:return;if(!enabled){js.cancel(JOB);return};if(js.getPendingJob(JOB)!=null)return;js.schedule(JobInfo.Builder(JOB,ComponentName(c,SyncJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(6*60*60*1000L).build())}
        internal fun notifyResult(c:Context,r:SyncResult){if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;val nm=c.getSystemService(NotificationManager::class.java)?:return;nm.createNotificationChannel(NotificationChannel("np-results","Rezultate experiment",NotificationManager.IMPORTANCE_DEFAULT));val intent=PendingIntent.getActivity(c,0,Intent(c,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT);nm.notify(60,Notification.Builder(c,"np-results").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("NeuroProbability · rezultate noi").setContentText(r.message).setStyle(Notification.BigTextStyle().bigText(r.message)).setContentIntent(intent).setAutoCancel(true).build())}
    }
}
