package com.neuroprobability

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.security.MessageDigest

internal fun ints(a:JSONArray)=List(a.length()){a.getInt(it)}
internal fun objects(a:JSONArray)=List(a.length()){a.getJSONObject(it)}
internal fun Config.json()=JSONObject().put("model",model).put("windows",JSONArray(windows)).put("count",count).put("candidates",candidates).put("overlap",overlap).put("weights",JSONArray(weights))
internal fun config(j:JSONObject)=Config(j.getString("model"),ints(j.getJSONArray("windows")),j.getInt("count"),j.getInt("candidates"),j.getInt("overlap"),j.getJSONArray("weights").let{a->List(a.length()){a.getDouble(it)}}).also{require(it.model in Config.presets.map{p->p.model})}
internal fun NumberInfo.json()=JSONObject().put("n",number).put("rank",rank).put("zone",zone).put("frequency",JSONArray(frequency)).put("frequency50",frequency50).put("velocity",velocity).put("trajectory",trajectory).put("score",score)
internal fun numberInfo(j:JSONObject)=NumberInfo(j.getInt("n"),j.getDouble("rank"),j.getInt("zone"),ints(j.getJSONArray("frequency")),j.getInt("frequency50"),j.getDouble("velocity"),j.getDouble("trajectory"),j.getDouble("score"))
internal fun Candidate.json()=JSONObject().put("balls",JSONArray(balls)).put("score",score).put("rank",rank)
internal fun tickets(a:JSONArray)=objects(a).map{ints(it.getJSONArray("balls"))}
internal fun hash(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
internal fun Config.id()=if(Config.presets.contains(this))"$model / standard" else "$model / custom ${hash(json().toString()).take(10)}"
internal val berlin:ZoneId=ZoneId.of("Europe/Berlin")
internal fun nowBerlin()=ZonedDateTime.now(berlin)
internal fun cutoff(date:LocalDate)=date.atTime(LocalTime.of(17,0)).atZone(berlin).toInstant()
internal data class SyncResult(val added:Int,val settled:Int,val message:String)

internal class ResearchStore(context:Context) {
    private val app=context.applicationContext
    private val dir=File(app.filesDir,"statistical-v6").apply{mkdirs()}
    private val csvFile=AtomicFile(File(dir,"active50.csv"))
    private val logFile=AtomicFile(File(dir,"research.json"))
    private val prefs=app.getSharedPreferences("np-v6-settings",Context.MODE_PRIVATE)
    companion object {private val lock=Any();const val SOURCE="https://raw.githubusercontent.com/daowa89/lottery-archive/main/de/lotto_6aus49/results.csv";const val REPO="https://raw.githubusercontent.com/DanGont1/NeuroProbability/main/app/src/main/assets/modern_ordered.csv"}
    private fun read(f:AtomicFile)=f.openRead().bufferedReader().use{it.readText()}
    private fun write(f:AtomicFile,text:String){val out=f.startWrite();try{out.write(text.toByteArray(Charsets.UTF_8));f.finishWrite(out)}catch(e:Exception){f.failWrite(out);throw e}}
    private fun archiveInternal():List<Draw>{
        val raw=if(csvFile.baseFile.exists())read(csvFile) else app.assets.open("modern_ordered.csv").bufferedReader().use{it.readText()}
        val rows=DrawArchive.parse(raw.lineSequence());require(rows.size==50){"Baza activă nu are 50 de extrageri"};val canonical=DrawArchive.csv(rows);if(!csvFile.baseFile.exists()||raw!=canonical)write(csvFile,canonical);return rows
    }
    private fun logInternal()=if(logFile.baseFile.exists())JSONObject(read(logFile))else JSONObject().put("schema",1).put("forecasts",JSONArray())
    fun archive()=synchronized(lock){archiveInternal()}
    fun forecasts()=synchronized(lock){objects(logInternal().getJSONArray("forecasts"))}
    fun activeModel()=prefs.getString("model","NP-04")?:"NP-04"
    fun setActive(model:String){prefs.edit().putString("model",model).apply()}
    fun getConfig(model:String):Config=prefs.getString("config-$model",null)?.let{config(JSONObject(it))}?:Config.presets.first{it.model==model}
    fun setConfig(c:Config){prefs.edit().putString("config-${c.model}",c.json().toString()).commit()}
    fun auto()=prefs.getBoolean("auto",true)
    fun setAuto(on:Boolean){prefs.edit().putBoolean("auto",on).commit()}
    fun status()=prefs.getString("status","Nicio sincronizare încă")?:""
    fun status(s:String){prefs.edit().putString("status",s).apply()}
    fun generate(c:Config):JSONObject=synchronized(lock){
        val rows=archiveInternal();require(rows.zipWithNext().all{(a,b)->DrawArchive.next(a.date)==b.date}){"Baza are date lipsă între extragerile de miercuri/sâmbătă. Completează extragerile verificate înainte de generare."};val target=DrawArchive.next(rows.last().date);val now=Instant.now();require(now.isBefore(cutoff(target))){"Extragerea $target este deja trecută sau după ora de blocare. Actualizează CSV-ul înainte de generare."}
        val ledger=logInternal();val arr=ledger.getJSONArray("forecasts");val id=hash("NP-RANK-05|$target|${c.json()}")
        objects(arr).firstOrNull{it.getString("id")==id}?.let{return@synchronized it}
        val seed=(20261203L+target.toEpochDay()*811L) and 0xffffffffL
        val info=RankEngine.analyze(rows,c);val chosen=RankEngine.select(info,c,seed);require(chosen.size==c.count){"Doar ${chosen.size}/${c.count} combinații respectă limita de suprapunere. Schimbă setările; nimic nu a fost salvat."}
        val control=RankEngine.select(info,c,seed,true);require(control.size==c.count){"Controlul aleatoriu nu poate respecta configurația."}
        val snapshot=JSONObject().put("id",id).put("formula","NP-RANK-05").put("target",target.toString()).put("created",now.toString()).put("baseFirst",rows.first().date.toString()).put("baseLast",rows.last().date.toString()).put("baseHash",hash(DrawArchive.csv(rows))).put("seed",seed).put("config",c.json()).put("variant",c.id()).put("numbers",JSONArray(info.map{it.json()})).put("tickets",JSONArray(chosen.map{it.json()})).put("control",JSONArray(control.map{it.json()}))
        // Recheck cutoff immediately before persistence, not after a result is known.
        require(Instant.now().isBefore(cutoff(target))){"Ora limită a fost depășită"}
        arr.put(snapshot);write(logFile,ledger.toString());snapshot
    }
    private fun settle(ledger:JSONObject,draws:List<Draw>):Int{
        val byDate=draws.associateBy{it.date.toString()};var n=0
        for(f in objects(ledger.getJSONArray("forecasts"))){val d=byDate[f.getString("target")]?:continue
            if(f.has("result")){
                val old=f.getJSONObject("result");require(ints(old.getJSONArray("balls")).sorted()==d.balls.sorted()){"Conflict cu raportul salvat ${d.date}"};continue
            }
            if(!Instant.parse(f.getString("created")).isBefore(cutoff(d.date)))continue
            val a=tickets(f.getJSONArray("tickets"));val b=tickets(f.getJSONArray("control"))
            val result=JSONObject().put("date",d.date.toString()).put("balls",JSONArray(d.balls.sorted())).put("checked",Instant.now().toString()).put("hist",JSONArray(RankEngine.histogram(a,d).toList())).put("controlHist",JSONArray(RankEngine.histogram(b,d).toList())).put("matches",JSONArray(a.map{t->JSONArray(t.filter{it in d.balls})}));f.put("result",result);n++
        };return n
    }
    fun merge(incoming:List<Draw>):SyncResult=synchronized(lock){
        require(incoming.all{!it.date.isAfter(nowBerlin().toLocalDate()) && !Instant.now().isBefore(cutoff(it.date))}){"Data extragerii este în viitor sau înaintea orei de blocare"}
        val old=archiveInternal();val next=DrawArchive.merge(old,incoming);val ledger=logInternal();val added=next.count{n->old.none{it.date==n.date}}
        val n=settle(ledger,(old+incoming).distinctBy{it.date});write(logFile,ledger.toString());write(csvFile,DrawArchive.csv(next))
        SyncResult(added,n,"$added extrageri noi · $n pronosticuri verificate · CSV: 50 · ultima ${next.last().date}")
    }
    private fun download(url:String):List<Draw>{val c=(URL(url).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=18000;setRequestProperty("User-Agent","NeuroProbability/6.0");useCaches=false};try{require(c.responseCode==200){"HTTP ${c.responseCode}"};return c.inputStream.bufferedReader().use{DrawArchive.parse(it.lineSequence())}}finally{c.disconnect()}}
    fun online():SyncResult{
        var added=0;var settled=0;val messages=mutableListOf<String>();var ok=false
        for((name,url) in listOf("CSV GitHub" to REPO,"Arhivă publică" to SOURCE))try{val rows=download(url);require(rows.size==50){"Sursa nu conține 50 extrageri"};val s=merge(rows);added+=s.added;settled+=s.settled;ok=true}catch(e:Exception){messages.add("$name: ${e.message}")}
        require(ok){messages.joinToString("; ")};val msg="$added extrageri noi · $settled pronosticuri verificate · ultima ${archive().last().date}"+if(messages.isEmpty())"" else "\n"+messages.joinToString("; ");status("${nowBerlin().toLocalDateTime().withNano(0)} · $msg");return SyncResult(added,settled,msg)
    }
    fun export():String=synchronized(lock){JSONObject().put("schema",1).put("activeCsv",DrawArchive.csv(archiveInternal())).put("ledger",logInternal()).put("configs",JSONArray(Config.presets.map{getConfig(it.model).json()})).put("activeModel",activeModel()).put("auto",auto()).toString(2)}
    fun restore(text:String):SyncResult=synchronized(lock){
        val b=JSONObject(text);require(b.getInt("schema")==1);val rows=DrawArchive.parse(b.getString("activeCsv").lineSequence());require(rows.size==50);val merged=DrawArchive.merge(archiveInternal(),rows);val configs=objects(b.getJSONArray("configs")).map(::config);require(configs.map{it.model}.toSet()==Config.presets.map{it.model}.toSet());val incoming=objects(b.getJSONObject("ledger").getJSONArray("forecasts"));val l=logInternal();val map=objects(l.getJSONArray("forecasts")).associateBy{it.getString("id")}.toMutableMap()
        for(f in incoming){val c=config(f.getJSONObject("config"));val target=LocalDate.parse(f.getString("target"));require(f.getString("id")==hash("NP-RANK-05|$target|${c.json()}"));require(Instant.parse(f.getString("created")).isBefore(cutoff(target)));for(k in listOf("tickets","control")){val ts=tickets(f.getJSONArray(k));require(ts.size==c.count&&ts.distinct().size==ts.size&&ts.all{it.size==6&&it.distinct().size==6&&it.all{n->n in 1..49}})};require(objects(f.getJSONArray("numbers")).size==49);val old=map[f.getString("id")];if(old==null)map[f.getString("id")]=f else if(!old.has("result")&&f.has("result")){require(old.getJSONArray("tickets").toString()==f.getJSONArray("tickets").toString());map[f.getString("id")]=f}}
        l.put("forecasts",JSONArray(map.values.toList()));val n=settle(l,merged);write(logFile,l.toString());write(csvFile,DrawArchive.csv(merged));configs.forEach(::setConfig);setActive(b.getString("activeModel").takeIf{it in Config.presets.map{p->p.model}}?:"NP-04");setAuto(b.optBoolean("auto",true));SyncResult(0,n,"Backup combinat; ${map.size} rapoarte; CSV 50")
    }
}
