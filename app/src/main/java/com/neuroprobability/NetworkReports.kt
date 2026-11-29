package com.neuroprobability

import android.content.Context
import android.os.Handler
import android.os.Looper

/** Stores only diagnostic reports. Active generation changes remain guarded by SyncStore. */
object NetworkReports {
    private val worker=java.util.concurrent.Executors.newSingleThreadExecutor()
    private val busy=mutableSetOf<Game>()
    @Synchronized fun busy(g:Game)=g in busy
    private fun prefs(c:Context)=c.getSharedPreferences("updates",Context.MODE_PRIVATE)
    fun key(g:Game,field:String)="comparison-$g-$field"
    fun current(c:Context,g:Game,rows:List<Draw>,size:Int)=prefs(c).getString(key(g,"hash"),null)==Research.digest(rows)&&prefs(c).getInt(key(g,"size"),0)==size
    @Synchronized private fun save(c:Context,g:Game,r:NetworkComparison.Report){
        val historyKey=key(g,"timeline")
        val timeline=prefs(c).getString(historyKey,"").orEmpty().lines().filter{it.isNotBlank()&&it.substringBefore('|')!=r.latestDate}.toMutableList()
        timeline.add((listOf(r.latestDate,r.incumbent.toString(),r.supportedSize.toString(),r.hash)+r.scores.map{((it.first+it.second)/2).toString()}).joinToString("|"))
        val edit=prefs(c).edit().putString(key(g,"hash"),r.hash).putInt(key(g,"size"),r.incumbent).putString(key(g,"summary"),NetworkComparison.summary(r)).putString(key(g,"graph"),r.scores.joinToString(";"){s->s.rates.joinToString(",")}).remove(key(g,"error"))
        for(n in NetworkComparison.sizes)edit.putString(key(g,"detail-$n"),NetworkComparison.details(r,n))
        edit.putString(historyKey,timeline.sortedBy{it.substringBefore('|')}.takeLast(60).joinToString("\n")).apply();ExternalVault.request(c)
    }
    fun validate(c:Context,g:Game,rows:List<Draw>,size:Int,fallback:Int,cancel:()->Boolean={false}):EvolutionSandbox.Result {
        if(rows.size<241)return EvolutionSandbox.validate(g,rows,size,fallback,cancel=cancel)
        val report=NetworkComparison.compare(g,rows,size,cancel=cancel)
        if(!cancel())save(c,g,report)
        // Independent, existing specialization gate; leave newest draw out of both validation windows.
        val prior=rows.dropLast(1)
        val result=EvolutionSandbox.validate(g,prior,size,report.supportedSize,cancel=cancel)
        if(result.accepted&&result.model!=null&&!cancel()){
            result.model.propose(Profile(g,prior.takeLast(400)))
            result.model.evaluate(rows.last().numbers)
        }
        return result.copy(reason=result.reason+" · ultima extragere separată: ${rows.last().date}")
    }
    fun request(c:Context,g:Game,rows:List<Draw>,size:Int,callback:(()->Unit)?=null){
        if(rows.size<241||current(c,g,rows,size))return
        synchronized(this){if(!busy.add(g))return}
        val app=c.applicationContext
        worker.execute {
            try{val r=NetworkComparison.compare(g,rows,size);if(Research.digest(SyncStore.readArchive(app,g).draws)==r.hash)save(app,g,r)}catch(e:Exception){prefs(app).edit().putString(key(g,"error"),e.message?:"Comparație eșuată").apply()}
            finally{synchronized(this){busy.remove(g)};Handler(Looper.getMainLooper()).post{callback?.invoke()}}
        }
    }
}
