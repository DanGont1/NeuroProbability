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
    var stateChanged:((Game)->Unit)?=null
    @Volatile var uiActive=false
    @Volatile var historyForegroundBusy=false
    // Accessed only from main looper. Heavy validation runs outside it.
    private val validating=mutableSetOf<Game>()
    fun hasValidation()=validating.isNotEmpty()
    fun archiveFile(c:Context,g:Game)=AtomicFile(File(c.filesDir,"draws-${g.name}.csv"))
    fun labFile(c:Context,g:Game)=AtomicFile(File(c.filesDir,"lab-live-${g.name}.bin"))
    fun readArchive(c:Context,g:Game):Archive{val a=Archive(g);try{archiveFile(c,g).openRead().bufferedReader().use{a.merge(a.parse(it.readText()))}}catch(_:java.io.FileNotFoundException){};return a}
    fun readLive(c:Context,g:Game):Lab=try{labFile(c,g).openRead().use{Lab.restore(g,it)}}catch(_:java.io.FileNotFoundException){Lab(g)}
    fun write(f:AtomicFile,block:(java.io.OutputStream)->Unit){val out=f.startWrite();try{block(out);f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}}
    fun saveLive(c:Context,l:Lab){write(labFile(c,l.game)){l.save(it)};ExternalVault.request(c)}
    fun expandIfReady(c:Context,l:Lab){if(l.target!=null||l.engine.pending)return;val desired=c.getSharedPreferences("updates",Context.MODE_PRIVATE).getInt("desired-${l.game}",9).coerceIn(9,81);if(l.engine.agents.size<desired){while(l.engine.agents.size<desired)l.engine.expand();saveLive(c,l);c.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().remove("rollbackFile-${l.game}").putInt("evolutionRound-${l.game}",l.engine.round).apply()}}
    fun generations(c:Context,g:Game,kind:String):List<File>{
        require(kind=="live"||kind=="history")
        val prefix=if(kind=="live")"generation-$g-" else "history-generation-$g-"
        return c.filesDir.listFiles().orEmpty().filter{it.isFile&&it.name.startsWith(prefix)&&it.name.endsWith(".bin")}.sortedByDescending{it.lastModified()}
    }
    fun archiveGeneration(c:Context,l:Lab,kind:String):File {
        require(kind=="live"||kind=="history")
        val prefix=if(kind=="live")"generation-${l.game}-" else "history-generation-${l.game}-"
        val file=File(c.filesDir,prefix+"${l.engine.round}-${java.util.UUID.randomUUID()}.bin")
        write(AtomicFile(file)){l.save(it)};return file
    }
    fun restoreGeneration(c:Context,l:Lab,kind:String,file:File){
        require(file in generations(c,l.game,kind)&&l.game !in validating)
        val prior=AtomicFile(file).openRead().use{Lab.restore(l.game,it)}
        require(l.target==null&&!l.engine.pending&&prior.target==null&&!prior.engine.pending)
        archiveGeneration(c,l,kind);GenerationRecovery.restoreParameters(l,prior)
        if(kind=="live"){
            saveLive(c,l);c.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().remove("rollbackFile-${l.game}").putInt("evolutionRound-${l.game}",l.engine.round).putInt("desired-${l.game}",l.engine.agents.size).putString("evolutionStatus-${l.game}","Revenire la ${file.name}; istoricul păstrat").apply()
        }else write(AtomicFile(File(c.filesDir,"lab-history-${l.game}.bin"))){l.save(it)}
    }
    fun evolve(c:Context,l:Lab):Boolean {
        val g=l.game;val context=c.applicationContext;val prefs=context.getSharedPreferences("updates",Context.MODE_PRIVATE)
        if(g in validating)return true
        if(!prefs.getBoolean("evolution-$g",false)||l.target!=null||l.engine.pending)return false
        val key="evolutionRound-$g";val since=l.engine.round-prefs.getInt(key,0)
        val previousName=prefs.getString("rollbackFile-$g",null)
        val previousFile=generations(context,g,"live").firstOrNull{it.name==previousName}
        if(since>=100&&previousFile!=null){
            val previous=runCatching{AtomicFile(previousFile).openRead().use{Lab.restore(g,it)}}.getOrNull()
            if(previous!=null){val recovery=GenerationRecovery.inspect(l,previous,prefs.getInt(key,0));if(recovery.rollback){restoreGeneration(context,l,"live",previousFile);prefs.edit().putString("evolutionStatus-$g",recovery.reason+" · parametri anteriori reactivați").apply();return false}}
        }
        if(since<100||l.history.size<100)return false
        val size=l.engine.agents.size;val review=EvolutionController.review(g,l.history,size,since)
        val sameGeneration=l.history.takeLast(100).all{row->Regex("A(\\d+):\\d+([✓×])").findAll(row.substringBefore('|')).count()==size}
        if(!sameGeneration)return false
        val candidate=when(review.action){EvolutionController.Action.EXPAND->minOf(81,size*3);EvolutionController.Action.CONTRACT->maxOf(9,size/3);else->size}
        val archive=readArchive(context,g);val rows=archive.draws;val hash=Research.digest(rows)
        if(rows.size<240)return false
        val original=java.io.ByteArrayOutputStream().also{l.save(it)}.toByteArray();val signature=PortableState.digest(original)
        val round=l.engine.round;validating.add(g);prefs.edit().putString("evolutionStatus-$g","Validare izolată $size → $candidate în curs").apply()
        Thread{val result=runCatching{NetworkReports.validate(context,g,rows,size,candidate)};Handler(Looper.getMainLooper()).post{
            validating.remove(g)
            try{val current=readLive(context,g);val currentArchive=readArchive(context,g);val signatureNow=PortableState.digest(java.io.ByteArrayOutputStream().also{current.save(it)}.toByteArray())
                // A manual selection, import, newer archive or toggle invalidates the test.
                if(signatureNow!=signature||Research.digest(currentArchive.draws)!=hash||!prefs.getBoolean("evolution-$g",false)){prefs.edit().putString("evolutionStatus-$g","Test abandonat: starea s-a schimbat").apply();return@post}
                val r=result.getOrThrow();if(r.accepted&&r.model!=null){val snapshot=AtomicFile(File(context.filesDir,"generation-$g-$round-${System.currentTimeMillis()}.bin"));write(snapshot){it.write(original)};current.engine.installValidated(r.model);saveLive(context,current);prefs.edit().putString("rollbackFile-$g",snapshot.baseFile.name).apply()}
                prefs.edit().putInt(key,round).putInt("desired-$g",current.engine.agents.size).putString("evolutionStatus-$g",r.reason+if(r.accepted)" · scoruri generație nouă de la zero" else "").apply()
                prepare(context,current,currentArchive)
            }catch(e:Exception){prefs.edit().putString("evolutionStatus-$g","Validare: ${e.message}").apply()}
            finally{ExternalVault.request(context);stateChanged?.invoke(g)}
        }}.start();return true
    }
    fun prepare(c:Context,l:Lab,a:Archive){if(l.game in validating)return;expandIfReady(c,l);if(evolve(c,l))return;if(!c.getSharedPreferences("updates",Context.MODE_PRIVATE).getBoolean("automaticLive",false)||l.target!=null||l.trainedUntil==null)return;val last=a.draws.lastOrNull()?.date?:return;val now=ZonedDateTime.now(ZoneId.of("Europe/Berlin"));val date=ExperimentTools.automaticTarget(l.game,now,last)?:return;val prefs=c.getSharedPreferences("updates",Context.MODE_PRIVATE);l.prepare(date,a.draws,prefs.getInt("setLimit-${l.game}",5).coerceIn(1,100),prefs.getBoolean("filterPatterns",false));saveLive(c,l)}
    fun ingest(c:Context,g:Game,rows:List<Draw>){val a=readArchive(c,g);val added=a.merge(rows);write(archiveFile(c,g)){it.write(a.csv().toByteArray())};val l=readLive(c,g);a.draws.firstOrNull{it.date==l.target}?.let{if(l.resolve(it)){saveLive(c,l)}};prepare(c,l,a);if(added>0&&!historyForegroundBusy&&g !in validating&&l.trainedUntil!=null)NetworkReports.request(c,g,a.draws,l.engine.agents.size);c.getSharedPreferences("updates",Context.MODE_PRIVATE).edit().putString("success-$g",Instant.now().toString()).putString("status-$g","$added extrageri noi").apply();ExternalVault.request(c)}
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

/** Opt-in background history processing. Bounded batches; never commits over a foreground edit. */
class HistorySync:JobService(){
    @Volatile private var generation=0
    override fun onStartJob(params:JobParameters):Boolean {
        if(SyncStore.uiActive||SyncStore.historyForegroundBusy)return false
        val prefs=getSharedPreferences("updates",MODE_PRIVATE)
        val token=++generation
        val tasks=mutableListOf<Triple<Game,List<Draw>,ByteArray?>>()
        for(g in Game.values())if(prefs.getBoolean("auto-history-$g",false))try{
            val rows=SyncStore.readArchive(this,g).draws
            val before=readRaw(g)
            if(rows.isNotEmpty())tasks.add(Triple(g,rows,before))
        }catch(e:Exception){prefs.edit().putString("history-bg-$g","Citire: ${e.message}").apply()}
        if(tasks.isEmpty())return false
        Thread{
            val completed=mutableListOf<Triple<Game,ByteArray?,ByteArray>>()
            val statuses=mutableMapOf<Game,String>()
            for((g,rows,before) in tasks){
                if(token!=generation||SyncStore.uiActive||SyncStore.historyForegroundBusy)break
                try{
                    val l=before?.let{Lab.restore(g,it.inputStream())}?:Lab(g)
                    val count=HistoryBatch.run(l,rows,25){token!=generation||SyncStore.uiActive||SyncStore.historyForegroundBusy}
                    if(count>0){val out=java.io.ByteArrayOutputStream().also{l.save(it)}.toByteArray();completed.add(Triple(g,before,out))}
                    statuses[g]="Fundal: $count extrageri · ${Session.status(l,rows)}"
                }catch(e:Exception){statuses[g]="Fundal: ${e.message}"}
            }
            Handler(Looper.getMainLooper()).post{
                if(token!=generation)return@post
                if(!SyncStore.uiActive&&!SyncStore.historyForegroundBusy){
                    for((g,before,out) in completed)try{
                        if(!prefs.getBoolean("auto-history-$g",false))continue
                        val current=readRaw(g)
                        val originalRows=tasks.first{it.first==g}.second
                        val currentRows=SyncStore.readArchive(this,g).draws
                        val sameArchive=currentRows.size>=originalRows.size&&Research.digest(currentRows.take(originalRows.size))==Research.digest(originalRows)
                        if(sameArchive&&((before==null&&current==null)||(before!=null&&current!=null&&before.contentEquals(current)))){
                            SyncStore.write(historyFile(g)){it.write(out)}
                        }else statuses[g]="Fundal: stare modificată; lot neaplicat"
                    }catch(e:Exception){statuses[g]="Salvare fundal: ${e.message}"}
                    for((g,status) in statuses)prefs.edit().putString("history-bg-$g",status).apply()
                }
                ExternalVault.request(this);jobFinished(params,false)
            }
        }.start();return true
    }
    private fun historyFile(g:Game)=AtomicFile(File(filesDir,"lab-history-$g.bin"))
    private fun readRaw(g:Game):ByteArray?=try{historyFile(g).openRead().use{it.readBytes()}}catch(_:java.io.FileNotFoundException){null}
    override fun onStopJob(params:JobParameters):Boolean{generation++;return true}
    companion object{
        fun schedule(c:Context){val scheduler=c.getSystemService(JobScheduler::class.java);if(scheduler.getPendingJob(411)==null)scheduler.schedule(JobInfo.Builder(411,ComponentName(c,HistorySync::class.java)).setRequiresBatteryNotLow(true).setPeriodic(15*60*1000L).setPersisted(true).build())}
    }
}
