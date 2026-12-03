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
internal fun isProspective(f:JSONObject)=Instant.parse(f.getString("created")).isBefore(cutoff(LocalDate.parse(f.getString("target"))))
internal data class SyncResult(val added:Int,val settled:Int,val message:String)

internal class ResearchStore(context:Context) {
    private val app=context.applicationContext
    private val dir=File(app.filesDir,"statistical-v6").apply{mkdirs()}
    private val csvFile=AtomicFile(File(dir,"active50.csv"))
    private val logFile=AtomicFile(File(dir,"research.json"))
    private val prefs=app.getSharedPreferences("np-v6-settings",Context.MODE_PRIVATE)
    companion object {private val lock=Any();const val OFFICIAL="https://m.westlotto.de/spielgemeinschaft/gewinnzahlen/gewinnzahlen.html";const val SOURCE="https://raw.githubusercontent.com/daowa89/lottery-archive/main/de/lotto_6aus49/results.csv";const val REPO="https://raw.githubusercontent.com/DanGont1/NeuroProbability/main/app/src/main/assets/modern_ordered.csv"}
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
    fun auto()=false
    fun setAuto(on:Boolean){prefs.edit().putBoolean("auto",false).commit()}
    fun status()=prefs.getString("status","Nicio sincronizare încă")?:""
    fun status(s:String){prefs.edit().putString("status",s).apply()}
    fun generate(c:Config, progress:(GenerationStep)->Unit={}):JSONObject=synchronized(lock){
        progress(GenerationStep("Validare bază activă",0,50))
        val rows=archiveInternal();require(rows.zipWithNext().all{(a,b)->DrawArchive.next(a.date)==b.date}){"Baza are date lipsă între extragerile de miercuri/sâmbătă. Completează extragerile verificate înainte de generare."};val target=DrawArchive.next(rows.last().date);val now=Instant.now()
        progress(GenerationStep("Validare bază activă",rows.size,50))
        val ledger=logInternal();val arr=ledger.getJSONArray("forecasts");val id=hash("NP-RANK-05|$target|${c.json()}")
        objects(arr).firstOrNull{it.getString("id")==id}?.let{progress(GenerationStep("Recuperat din memoria locală",1,1));return@synchronized it}
        val seed=(20261203L+target.toEpochDay()*811L) and 0xffffffffL
        val info=RankEngine.analyze(rows,c,progress);val chosen=RankEngine.select(info,c,seed,progress=progress);require(chosen.size==c.count){"Doar ${chosen.size}/${c.count} combinații respectă limita de suprapunere. Schimbă setările; nimic nu a fost salvat."}
        val control=RankEngine.select(info,c,seed,true,progress);require(control.size==c.count){"Controlul aleatoriu nu poate respecta configurația."}
        val snapshot=JSONObject().put("id",id).put("formula","NP-RANK-05").put("target",target.toString()).put("created",now.toString()).put("baseFirst",rows.first().date.toString()).put("baseLast",rows.last().date.toString()).put("baseHash",hash(DrawArchive.csv(rows))).put("seed",seed).put("config",c.json()).put("variant",c.id()).put("numbers",JSONArray(info.map{it.json()})).put("tickets",JSONArray(chosen.map{it.json()})).put("control",JSONArray(control.map{it.json()}))
        // Use the actual persistence time; late reports remain retrospective.
        snapshot.put("created",Instant.now().toString()).put("retrospective",!isProspective(snapshot))
        progress(GenerationStep("Salvare raport local",0,1));arr.put(snapshot);write(logFile,ledger.toString());progress(GenerationStep("Salvare raport local",1,1));snapshot
    }
    private fun settle(ledger:JSONObject,draws:List<Draw>):Int{
        val byDate=draws.associateBy{it.date.toString()};var n=0
        for(f in objects(ledger.getJSONArray("forecasts"))){val d=byDate[f.getString("target")]?:continue
            if(f.has("result")){
                val old=f.getJSONObject("result");require(ints(old.getJSONArray("balls")).sorted()==d.balls.sorted()){"Conflict cu raportul salvat ${d.date}"};continue
            }
            val a=tickets(f.getJSONArray("tickets"));val b=tickets(f.getJSONArray("control"))
            val result=JSONObject().put("date",d.date.toString()).put("balls",JSONArray(d.balls.sorted())).put("checked",Instant.now().toString()).put("hist",JSONArray(RankEngine.histogram(a,d).toList())).put("controlHist",JSONArray(RankEngine.histogram(b,d).toList())).put("matches",JSONArray(a.map{t->JSONArray(t.filter{it in d.balls})}));f.put("result",result);n++
        };return n
    }
    // Keep only metadata for the active 50 draws. Historical forecast snapshots remain separate.
    private fun zoneHistory(l:JSONObject)=l.optJSONObject("drawZones")?:JSONObject().also{l.put("drawZones",it)}
    private fun zoneKey(d:Draw)=hash(d.balls.sorted().joinToString(","))
    private fun captureZones(l:JSONObject,old:List<Draw>,incoming:List<Draw>,next:List<Draw>){
        val h=zoneHistory(l)
        for(r in DrawZoneHistory.capture(old,incoming)){
            val key=r.date.toString();val models=JSONObject();for((m,z) in r.models)models.put(m,JSONArray(z))
            if(!h.has(key))h.put(key,JSONObject().put("ballsHash",hash(r.balls.joinToString(","))).put("models",models))
        }
        val keep=next.map{it.date.toString()}.toSet();val remove=h.keys().asSequence().filter{it !in keep}.toList();remove.forEach{h.remove(it)}
    }
    fun archiveZones(rows:List<Draw>,model:String):Map<LocalDate,List<Int>> = synchronized(lock){
        require(model in Config.presets.map{it.model});val l=logInternal();val h=zoneHistory(l)
        val reports=objects(l.getJSONArray("forecasts")).filter{config(it.getJSONObject("config"))==Config.presets.first{c->c.model==model}}.associateBy{it.getString("target")}
        rows.mapNotNull{d->
            val key=d.date.toString();val record=h.optJSONObject(key)
            val saved=if(record!=null&&record.optString("ballsHash")==zoneKey(d))record.optJSONObject("models")?.optJSONArray(model)?.let(::ints) else null
            val f=reports[key];val fallback=if(f!=null&&f.has("result")&&ints(f.getJSONObject("result").getJSONArray("balls")).sorted()==d.balls.sorted()&&DrawArchive.next(LocalDate.parse(f.getString("baseLast")))==d.date){val zones=objects(f.getJSONArray("numbers")).associate{it.getInt("n") to it.getInt("zone")};d.balls.sorted().map{zones[it]?:-1}}else null
            (saved?:fallback)?.takeIf{it.size==6&&it.all{z->z in 0..2}}?.let{d.date to it}
        }.toMap()
    }
    private fun restoreZones(l:JSONObject,source:JSONObject?,rows:List<Draw>){
        if(source==null)return;val h=zoneHistory(l)
        for(d in rows){val key=d.date.toString();if(h.has(key))continue;val entry=source.optJSONObject(key)?:continue;if(entry.optString("ballsHash")!=zoneKey(d))continue;val models=entry.optJSONObject("models")?:continue;val verified=JSONObject()
            for(c in Config.presets){val a=models.optJSONArray(c.model)?:continue;val z=runCatching{ints(a)}.getOrNull()?:continue;if(z.size==6&&z.all{it in 0..2})verified.put(c.model,JSONArray(z))}
            if(verified.length()>0)h.put(key,JSONObject().put("ballsHash",zoneKey(d)).put("models",verified))
        }
    }
    fun merge(incoming:List<Draw>):SyncResult=synchronized(lock){
        require(incoming.all{!it.date.isAfter(nowBerlin().toLocalDate()) && !Instant.now().isBefore(cutoff(it.date))}){"Data extragerii este în viitor sau înaintea orei de blocare"}
        val old=archiveInternal();val next=DrawArchive.merge(old,incoming);val ledger=logInternal();val added=next.count{n->old.none{it.date==n.date}}
        captureZones(ledger,old,incoming,next)
        val before=objects(ledger.getJSONArray("forecasts")).filter{it.has("result")}.map{it.getString("id")}.toSet()
        val n=settle(ledger,(old+incoming).distinctBy{it.date});val checked=objects(ledger.getJSONArray("forecasts")).filter{it.has("result")&&it.getString("id") !in before}.map{f->"${f.getString("target")} · ${f.getString("variant")}: "+ints(f.getJSONObject("result").getJSONArray("hist")).mapIndexed{i,v->"$i=$v"}.joinToString(" · ")};write(logFile,ledger.toString());write(csvFile,DrawArchive.csv(next))
        SyncResult(added,n,"$added extrageri noi · $n pronosticuri verificate · CSV: 50 · ultima ${next.last().date}"+if(checked.isEmpty())"" else "\n"+checked.joinToString("\n"))
    }
    private fun download(url:String):List<Draw>{val c=(URL(url).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=18000;setRequestProperty("User-Agent","NeuroProbability/6.0");useCaches=false};try{require(c.responseCode==200){"HTTP ${c.responseCode}"};return c.inputStream.bufferedReader().use{DrawArchive.parse(it.lineSequence())}}finally{c.disconnect()}}
    fun stale(rows:List<Draw> = archive())= !Instant.now().isBefore(cutoff(DrawArchive.next(rows.last().date)))
    private fun official():Draw {
        val urls=listOf(OFFICIAL,"https://www.westlotto.de/infos-und-zahlen/gewinnzahlen/lotto/gewinnzahlen-lotto.html")
        val errors=mutableListOf<String>()
        for(url in urls)try{
            val c=(URL(url).openConnection() as HttpURLConnection).apply{connectTimeout=10000;readTimeout=15000;setRequestProperty("User-Agent","Mozilla/5.0 NeuroProbability/6.1");useCaches=false}
            try{require(c.responseCode==200){"HTTP ${c.responseCode}"};val raw=c.inputStream.bufferedReader().use{it.readText()};val visible=android.text.Html.fromHtml(raw.replace(Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>")," ").replace(Regex("(?i)</?(?:span|li|div|p|h[1-6]|td|br|strong|b)\\b[^>]*>")," "),android.text.Html.FROM_HTML_MODE_LEGACY).toString();val d=OfficialLatest.parse(visible);require(!d.date.isAfter(nowBerlin().toLocalDate())&&!Instant.now().isBefore(cutoff(d.date))){"Dată nevalidă"};return d}finally{c.disconnect()}
        }catch(e:Exception){errors.add(e.message?:"Eroare")}
        error(errors.joinToString("; "))
    }
    fun online():SyncResult{
        var added=0;var settled=0;val messages=mutableListOf<String>();var ok=false
        for((name,url) in listOf("CSV GitHub" to REPO,"Arhivă publică" to SOURCE))try{val rows=download(url);require(rows.size==50){"Sursa nu conține 50 extrageri"};val s=merge(rows);added+=s.added;settled+=s.settled;ok=true;if(s.settled>0)messages.add(s.message)}catch(e:Exception){messages.add("$name: ${e.message}")}
        if(stale())try{val d=official();val current=archive();OfficialLatest.appendIfNext(current,d);val s=merge(listOf(d));added+=s.added;settled+=s.settled;ok=true;messages.add("WestLotto: ${d.date}");if(s.settled>0)messages.add(s.message)}catch(e:Exception){messages.add("WestLotto: ${e.message}")}
        require(ok){messages.joinToString("; ")};val latest=archive();val msg="$added extrageri noi · $settled pronosticuri verificate · ultima ${latest.last().date}"+(if(stale(latest))"\nLipsește ${DrawArchive.next(latest.last().date)}; poți genera retrospectiv, dar sursa nu are încă rezultatul." else "\nBază actualizată pentru ${DrawArchive.next(latest.last().date)}")+if(messages.isEmpty())"" else "\n"+messages.joinToString("; ");status("${nowBerlin().toLocalDateTime().withNano(0)} · $msg");return SyncResult(added,settled,msg)
    }
    // Uses a copy of the bundled 50 rows; never alters active50.csv, ledger, or settings.
    fun syncTest():String {
        val initial=app.assets.open("modern_ordered.csv").bufferedReader().use{DrawArchive.parse(it.lineSequence())};require(initial.size==50)
        var test=initial;val report=mutableListOf("TEST IZOLAT (fără modificarea datelor reale)","Inițial: ${initial.size}/50 · ${initial.first().date} — ${initial.last().date}")
        for((name,url) in listOf("CSV GitHub" to REPO,"Arhivă publică" to SOURCE))try{val rows=download(url);require(rows.size==50);test=DrawArchive.merge(test,rows);report.add("$name: ${rows.last().date}")}catch(e:Exception){report.add("$name: ${e.message}")}
        if(stale(test))try{val d=official();test=OfficialLatest.appendIfNext(test,d);report.add("WestLotto: ${d.date}")}catch(e:Exception){report.add("WestLotto: ${e.message}")}
        val continuous=test.zipWithNext().all{(a,b)->DrawArchive.next(a.date)==b.date};val added=test.filter{d->initial.none{it.date==d.date}};val removed=initial.filter{d->test.none{it.date==d.date}}
        report.add("Final: ${test.size}/50 · ${test.first().date} — ${test.last().date}");report.add("Adăugate: ${added.joinToString{it.date.toString()}.ifEmpty{"niciuna"}}\nEliminate: ${removed.joinToString{it.date.toString()}.ifEmpty{"niciuna"}}")
        report.add(if(added.isNotEmpty()&&continuous&&!stale(test))"TEST REUȘIT · următoarea țintă ${DrawArchive.next(test.last().date)}" else "TEST NECONCLUDENT · sursa este încă întârziată, incompletă sau nu are date noi")
        return report.joinToString("\n")
    }
    fun export():String=synchronized(lock){JSONObject().put("schema",1).put("activeCsv",DrawArchive.csv(archiveInternal())).put("ledger",logInternal()).put("configs",JSONArray(Config.presets.map{getConfig(it.model).json()})).put("activeModel",activeModel()).put("auto",auto()).toString(2)}
    fun restore(text:String):SyncResult=synchronized(lock){
        val b=JSONObject(text);require(b.getInt("schema")==1);val rows=DrawArchive.parse(b.getString("activeCsv").lineSequence());require(rows.size==50);val merged=DrawArchive.merge(archiveInternal(),rows);val configs=objects(b.getJSONArray("configs")).map(::config);require(configs.map{it.model}.toSet()==Config.presets.map{it.model}.toSet());val incoming=objects(b.getJSONObject("ledger").getJSONArray("forecasts"));val l=logInternal();val map=objects(l.getJSONArray("forecasts")).associateBy{it.getString("id")}.toMutableMap()
        for(f in incoming){val c=config(f.getJSONObject("config"));val target=LocalDate.parse(f.getString("target"));require(f.getString("id")==hash("NP-RANK-05|$target|${c.json()}"));Instant.parse(f.getString("created"));f.put("retrospective",!isProspective(f));for(k in listOf("tickets","control")){val ts=tickets(f.getJSONArray(k));require(ts.size==c.count&&ts.distinct().size==ts.size&&ts.all{it.size==6&&it.distinct().size==6&&it.all{n->n in 1..49}})};require(objects(f.getJSONArray("numbers")).size==49);val old=map[f.getString("id")];if(old==null)map[f.getString("id")]=f else if(!old.has("result")&&f.has("result")){require(old.getJSONArray("tickets").toString()==f.getJSONArray("tickets").toString());map[f.getString("id")]=f}}
        l.put("forecasts",JSONArray(map.values.toList()));captureZones(l,archiveInternal(),rows,merged);restoreZones(l,b.getJSONObject("ledger").optJSONObject("drawZones"),merged);val n=settle(l,merged);write(logFile,l.toString());write(csvFile,DrawArchive.csv(merged));configs.forEach(::setConfig);setActive(b.getString("activeModel").takeIf{it in Config.presets.map{p->p.model}}?:"NP-04");setAuto(b.optBoolean("auto",true));SyncResult(0,n,"Backup combinat; ${map.size} rapoarte; CSV 50")
    }
}
