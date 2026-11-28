package com.neuroprobability

import android.app.job.JobService
import android.app.job.JobParameters
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.util.AtomicFile
import android.os.Handler
import android.os.Looper
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

// File mutations run on the Android main looper, including JobService callbacks.
object SyncStore {
    var foreground:((Game,List<Draw>)->Unit)?=null
    fun archiveFile(c:Context,g:Game)=AtomicFile(File(c.filesDir,"draws-${g.name}.csv"))
    fun labFile(c:Context,g:Game)=AtomicFile(File(c.filesDir,"lab-live-${g.name}.bin"))
    fun readArchive(c:Context,g:Game):Archive{val a=Archive(g);try{archiveFile(c,g).openRead().bufferedReader().use{a.merge(a.parse(it.readText()))}}catch(_:java.io.FileNotFoundException){};return a}
    fun readLive(c:Context,g:Game):Lab=try{labFile(c,g).openRead().use{Lab.restore(g,it)}}catch(_:java.io.FileNotFoundException){Lab(g)}
    fun write(f:AtomicFile,block:(java.io.OutputStream)->Unit){val out=f.startWrite();try{block(out);f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}}
    fun saveLive(c:Context,l:Lab)=write(labFile(c,l.game)){l.save(it)}
    fun expandIfReady(c:Context,l:Lab){if(l.target!=null||l.engine.pending)return;val desired=c.getSharedPreferences("updates",Context.MODE_PRIVATE).getInt("desired-${l.game}",9).coerceIn(9,81);if(l.engine.agents.size<desired){while(l.engine.agents.size<desired)l.engine.expand();saveLive(c,l)}}
    fun evolve(c:Context,l:Lab){
        val prefs=c.getSharedPreferences("updates",Context.MODE_PRIVATE)
        if(!prefs.getBoolean("evolution-${l.game}",false)||l.target!=null||l.engine.pending)return
        val key="evolutionRound-${l.game}";val since=l.engine.round-prefs.getInt(key,0)
        val review=EvolutionController.review(l.game,l.history,l.engine.agents.size,since)
        prefs.edit().putString("evolutionStatus-${l.game}",review.reason).apply()
        if(review.action==EvolutionController.Action.HOLD)return
        // A recoverable snapshot of the generation before any structural change.
        val f=AtomicFile(File(c.filesDir,"generation-${l.game}-${l.engine.round}.bin"));write(f){l.save(it)}
        val old=l.engine.agents.size
        if(review.action==EvolutionController.Action.EXPAND)l.engine.expand() else l.engine.contract()
        saveLive(c,l)
        prefs.edit().putInt(key,l.engine.round).putInt("desired-${l.game}",l.engine.agents.size).putString("evolutionStatus-${l.game}","${l.lastDate}: $old → ${l.engine.agents.size}; ${review.reason}").apply()
    }
    fun prepare(c:Context,l:Lab,a:Archive){expandIfReady(c,l);if(!c.getSharedPreferences("updates",Context.MODE_PRIVATE).getBoolean("automaticLive",false)||l.target!=null)return;val last=a.draws.lastOrNull()?.date?:return;val now=ZonedDateTime.now(ZoneId.of("Europe/Berlin"));val date=ExperimentTools.automaticTarget(l.game,now,last)?:return;val prefs=c.getSharedPreferences("updates",Context.MODE_PRIVATE);l.prepare(date,a.draws,prefs.getInt("setLimit-${l.game}",5).coerceIn(1,100),prefs.getBoolean("filterPatterns",false));saveLive(c,l)}
    fun ingest(c:Context,g:Game,rows:List<Draw>){val a=readArchive(c,g);val added=a.merge(rows);write(archiveFile(c,g)){it.write(a.csv().toByteArray())};val l=readLive(c,g);a.draws.firstOrNull{it.date==l.target}?.let{if(l.resolve(it)){saveLive(c,l);evolve(c,l)}};prepare(c,l,a);c.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().putString("success-$g",Instant.now().toString()).putString("status-$g","$added extrageri noi").apply()}
}
class BackgroundSync:JobService(){
    @Volatile private var generation=0
    override fun onStartJob(params:JobParameters):Boolean {
        val token=++generation
        Thread {var failed=false;val downloaded=mutableMapOf<Game,List<Draw>>();val errors=mutableMapOf<Game,String>();for(g in Game.values()){if(token!=generation)return@Thread;try{val a=Archive(g);a.merge(a.parse(download(g),true));downloaded[g]=a.draws}catch(e:Exception){failed=true;errors[g]=e.message?:"Eroare"}}
            Handler(Looper.getMainLooper()).post {if(token==generation){val prefs=getSharedPreferences("updates",MODE_PRIVATE);for((g,error) in errors)prefs.edit().putString("status-$g","Fundal: $error").apply();for((g,rows) in downloaded){try{val foreground=SyncStore.foreground;if(foreground!=null)foreground(g,rows) else SyncStore.ingest(this,g,rows);prefs.edit().putString("background-$g",Instant.now().toString()).apply()}catch(e:Exception){failed=true;prefs.edit().putString("status-$g","Fundal: ${e.message}").apply()}};jobFinished(params,failed)}}
        }.start();return true
    }
    override fun onStopJob(params:JobParameters):Boolean {generation++;return true}
    companion object {
        fun schedule(c:Context){val scheduler=c.getSystemService(JobScheduler::class.java);if(scheduler.getPendingJob(410)==null)scheduler.schedule(JobInfo.Builder(410,ComponentName(c,BackgroundSync::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(15*60*1000L).setPersisted(true).build())}
        fun download(g:Game):String {val conn=java.net.URL(Archive(g).url).openConnection() as java.net.HttpURLConnection;conn.connectTimeout=10000;conn.readTimeout=15000;return try{conn.inputStream.bufferedReader().use{it.readText()}}finally{conn.disconnect()}}
    }
}
