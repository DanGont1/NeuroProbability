package com.neuroprobability

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.text.Html
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal class EuroStore(context:Context):SQLiteOpenHelper(context.applicationContext,"eurojackpot-v1.db",null,2){
    private val app=context.applicationContext
    companion object {private val lock=Any();const val SOURCE="https://www.westlotto.de/eurojackpot/gewinnzahlen/gewinnzahlen.html"}
    private fun schema(db:SQLiteDatabase){db.execSQL("CREATE TABLE active (id INTEGER PRIMARY KEY CHECK(id=1), csv TEXT NOT NULL)");db.execSQL("CREATE TABLE rounds (date TEXT PRIMARY KEY, digest TEXT NOT NULL, payload BLOB NOT NULL, summary TEXT NOT NULL)")}
    private fun planSchema(db:SQLiteDatabase){db.execSQL("CREATE TABLE IF NOT EXISTS plans (date TEXT PRIMARY KEY, digest TEXT NOT NULL, payload BLOB NOT NULL)")}
    override fun onCreate(db:SQLiteDatabase){schema(db);planSchema(db);val seed=app.assets.open("euro_seed.csv").bufferedReader().use{it.readText()};setBase(db,EuroCore.parse(seed))}
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){require(oldVersion==1&&newVersion==2);planSchema(db)}
    private fun setBase(db:SQLiteDatabase,rows:List<EuroDraw>){val v=ContentValues().apply{put("id",1);put("csv",EuroCore.csv(rows))};db.insertWithOnConflict("active",null,v,SQLiteDatabase.CONFLICT_REPLACE).also{check(it!=-1L)}}
    private fun base(db:SQLiteDatabase)=db.rawQuery("SELECT csv FROM active WHERE id=1",null).use{check(it.moveToFirst());EuroCore.parse(it.getString(0)).also(EuroCore::validBase)}
    fun archive()=synchronized(lock){base(readableDatabase)}
    private fun pack(s:String):ByteArray {val o=ByteArrayOutputStream();GZIPOutputStream(o).use{it.write(s.toByteArray(Charsets.UTF_8))};return o.toByteArray()}
    private fun unpack(b:ByteArray,h:String):JSONObject {val s=GZIPInputStream(b.inputStream()).bufferedReader(Charsets.UTF_8).use{it.readText()};require(hash(s)==h){"Dovezi EuroJackpot deteriorate"};return JSONObject(s)}
    private fun info(a:EuroInfo)=JSONObject().put("n",a.n).put("rank",a.rank).put("zone",a.zone).put("f",JSONArray(a.freq)).put("f50",a.f50).put("v",a.v).put("v5",a.v5)
    private fun record(base:List<EuroDraw>,d:EuroDraw,plan:List<EuroPlannedModel> = EuroCore.plan(base,d.date)):JSONObject {
        val ms=EuroCore.settle(plan,d);return JSONObject().put("version",EuroCore.VERSION).put("date",d.date.toString()).put("actual",d.row()).put("base",EuroCore.csv(base)).put("mode","RETROSPECTIV").put("models",JSONArray(ms.map{m->JSONObject().put("id",m.id).put("windows",JSONArray(m.windows)).put("main",JSONArray(m.main.map(::info))).put("extra",JSONArray(m.extra.map(::info))).put("trials",JSONArray(m.trials.map{t->JSONObject().put("id",t.id).put("weights",JSONArray(t.weights)).put("hits",JSONArray(t.hits)).put("control",JSONArray(t.control)).put("evidence",JSONArray(t.evidence)).put("controls",JSONArray(t.controls))}))}))
    }
    private fun summary(r:JSONObject)=JSONArray(objects(r.getJSONArray("models")).flatMap{m->objects(m.getJSONArray("trials")).map{t->JSONObject().put("model",m.getString("id")).put("id",t.getString("id")).put("hits",t.getJSONArray("hits")).put("control",t.getJSONArray("control"))}}).toString()
    private fun find(db:SQLiteDatabase,date:String)=db.rawQuery("SELECT payload,digest FROM rounds WHERE date=?",arrayOf(date)).use{if(it.moveToFirst())unpack(it.getBlob(0),it.getString(1))else null}
    private fun insert(db:SQLiteDatabase,r:JSONObject){val date=r.getString("date");val old=find(db,date);if(old!=null){require(old.toString()==r.toString()){"Conflict Observer EuroJackpot $date"};return};val s=r.toString();val b=pack(s);val digest=hash(s);check(unpack(b,digest).toString()==s);db.insertOrThrow("rounds",null,ContentValues().apply{put("date",date);put("digest",digest);put("payload",b);put("summary",summary(r))})}
    private fun planData(rows:List<EuroDraw>,target:LocalDate,models:List<EuroPlannedModel>):JSONObject = JSONObject().put("version","EJ-PLAN-01").put("date",target.toString()).put("base",EuroCore.csv(rows)).put("models",JSONArray(models.map{m->JSONObject().put("id",m.id).put("windows",JSONArray(m.windows)).put("main",JSONArray(m.main.map(::info))).put("extra",JSONArray(m.extra.map(::info))).put("trials",JSONArray(m.trials.map{t->JSONObject().put("id",t.id).put("chosen",JSONArray(t.chosen.map{it.text()})).put("control",JSONArray(t.control.map{it.text()}))}))}))
    private fun findPlan(db:SQLiteDatabase,date:String)=db.rawQuery("SELECT payload,digest FROM plans WHERE date=?",arrayOf(date)).use{if(it.moveToFirst())unpack(it.getBlob(0),it.getString(1))else null}
    private fun insertPlan(db:SQLiteDatabase,p:JSONObject){val date=p.getString("date");val old=findPlan(db,date);if(old!=null){require(old.getJSONObject("data").toString()==p.getJSONObject("data").toString()){"Conflict plan EuroJackpot $date"};return};val s=p.toString();val digest=hash(s);val bytes=pack(s);check(unpack(bytes,digest).toString()==s);db.insertOrThrow("plans",null,ContentValues().apply{put("date",date);put("digest",digest);put("payload",bytes)})}
    private fun validatedPlan(p:JSONObject,rows:List<EuroDraw>,target:LocalDate):List<EuroPlannedModel>{require(p.getString("date")==target.toString());Instant.parse(p.getString("created"));val models=EuroCore.plan(rows,target);require(p.getJSONObject("data").toString()==planData(rows,target,models).toString()){"Planul salvat nu corespunde bazei/algoritmului"};return models}
    fun generatePlan():JSONObject=synchronized(lock){val db=writableDatabase;val rows=base(db);val target=EuroCore.next(rows.last().date);findPlan(db,target.toString())?.let{return@synchronized it};val models=EuroCore.plan(rows,target);val p=JSONObject().put("date",target.toString()).put("created",Instant.now().toString()).put("data",planData(rows,target,models));insertPlan(db,p);p}
    fun activePlan():JSONObject?=synchronized(lock){val db=readableDatabase;findPlan(db,EuroCore.next(base(db).last().date).toString())}
    fun planLabel(date:String):String=synchronized(lock){val p=findPlan(readableDatabase,date)?:return@synchronized "RETROSPECTIV · fără plan salvat înainte de import";val before=Instant.parse(p.getString("created")).isBefore(LocalDate.parse(date).atStartOfDay(ZoneId.of("Europe/Berlin")).toInstant());if(before)"Plan salvat înainte de ziua extragerii · ceas local" else "RETROSPECTIV · plan salvat înainte de import, după începutul zilei extragerii"}
    fun activeModel():String=app.getSharedPreferences("ej-settings",Context.MODE_PRIVATE).getString("model","EJ-04")?.takeIf{it in (1..4).map{n->"EJ-0$n"}}?:"EJ-04"
    fun setActiveModel(model:String){require(model in (1..4).map{"EJ-0$it"});app.getSharedPreferences("ej-settings",Context.MODE_PRIVATE).edit().putString("model",model).apply()}
    fun resetExperiment():String=synchronized(lock){val db=writableDatabase;val rows=app.assets.open("euro_seed.csv").bufferedReader().use{EuroCore.parse(it.readText())};EuroCore.validBase(rows);require(rows.last().date==LocalDate.of(2026,11,27));db.beginTransaction();try{db.execSQL("DELETE FROM plans");db.execSQL("DELETE FROM rounds");setBase(db,rows);db.setTransactionSuccessful();"EuroJackpot resetat · CSV 50 · ultima ${rows.last().date} · Observer 0 · LOTTO neafectat"}finally{db.endTransaction()}}
    private fun published(d:EuroDraw):Boolean {val now=ZonedDateTime.now(ZoneId.of("Europe/Berlin"));return d.date<now.toLocalDate()||d.date==now.toLocalDate()&&now.hour>=20}
    fun merge(incoming:List<EuroDraw>):String=synchronized(lock){
        require(incoming.isNotEmpty()&&incoming.all(::published)){"Date viitoare sau extragere încă nepublicată"};val db=writableDatabase;db.beginTransaction();try{var rows=base(db);var added=0
            for(d in incoming.sortedBy{it.date}){val known=rows.find{it.date==d.date};if(known!=null){require(known==d){"Conflict ${d.date}"};continue};if(d.date<=rows.last().date){val old=find(db,d.date.toString());if(old!=null)require(old.getString("actual")==d.row());continue};require(EuroCore.next(rows.last().date)==d.date){"Lipsește ${EuroCore.next(rows.last().date)}; importă CSV în ordine"};require(added==0){"Importă o singură rundă nouă per actualizare"};val plan=findPlan(db,d.date.toString())?:error("Generează și salvează întâi testul virtual pentru ${d.date}");val models=validatedPlan(plan,rows,d.date);insert(db,record(rows,d,models));rows=rows.drop(1)+d;added++};setBase(db,rows);db.setTransactionSuccessful();"$added extrageri noi · CSV 50 · ultima ${rows.last().date} · $added runde Observer verificate din plan"
        }finally{db.endTransaction()}}
    private fun visible(url:String):String {
        val c=(URL(url).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=18000;setRequestProperty("User-Agent","Mozilla/5.0 NeuroProbability/7.0");useCaches=false}
        try{require(c.responseCode==200){"HTTP ${c.responseCode}"};val raw=c.inputStream.bufferedReader().use{it.readText()};val clean=raw.replace(Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>")," ").replace(Regex("(?is)<[^>]+>")," ");return Html.fromHtml(clean,Html.FROM_HTML_MODE_LEGACY).toString()}finally{c.disconnect()}
    }
    fun online():String=synchronized(lock){
        val rows=base(readableDatabase);val target=EuroCore.next(rows.last().date)
        require(findPlan(readableDatabase,target.toString())!=null){"Generează întâi testul virtual pentru $target"}
        val official=runCatching{EuroCore.parseOfficial(visible(SOURCE))}
        val latest=official.getOrNull()
        if(latest!=null&&latest.date<=rows.last().date)return@synchronized merge(listOf(latest))+" · WestLotto"
        if(latest!=null&&latest.date==target)return@synchronized merge(listOf(latest))+" · WestLotto"
        val archiveUrl="https://eurojackpot-statistik.de/en/eurojackpot/archive/${target.year}"
        val historical=runCatching{EuroCore.parseArchive(visible(archiveUrl),target)}.getOrElse{e->error("Runda $target nu a putut fi confirmată online. WestLotto: ${official.exceptionOrNull()?.message?:latest?.date}. Arhivă: ${e.message}. Poți importa CSV verificat.")}
        merge(listOf(historical))+" · arhivă secundară EuroJackpot-Statistik · o singură rundă"
    }
    fun selfTest(rows:List<EuroDraw>):String {
        EuroCore.validBase(rows);val d=EuroDraw(EuroCore.next(rows.last().date),listOf(1,2,3,4,5),listOf(1,2));val r=record(rows,d);val db=SQLiteDatabase.create(null)
        try{schema(db);planSchema(db);setBase(db,rows);check(base(db)==rows);val models=EuroCore.plan(rows,d.date);val p=JSONObject().put("date",d.date.toString()).put("created",Instant.now().toString()).put("data",planData(rows,d.date,models));insertPlan(db,p);insertPlan(db,p);check(findPlan(db,d.date.toString())?.toString()==p.toString());check(record(rows,d,validatedPlan(p,rows,d.date)).toString()==r.toString());insert(db,r);insert(db,r);check(find(db,d.date.toString())?.toString()==r.toString());check(db.rawQuery("SELECT COUNT(*) FROM rounds",null).use{check(it.moveToFirst());it.getInt(0)}==1);check(runCatching{insert(db,JSONObject(r.toString()).put("actual","CONFLICT"))}.isFailure);check(find(db,d.date.toString())?.toString()==r.toString());val m=objects(r.getJSONArray("models"));check(m.size==4&&m.all{it.getJSONArray("trials").length()==13});for(t in m.flatMap{objects(it.getJSONArray("trials"))})check(ints(t.getJSONArray("hits")).sum()==10&&ints(t.getJSONArray("control")).sum()==10);check(objects(JSONArray(summary(r))).size==52);db.beginTransaction();try{setBase(db,rows.drop(1)+d)}finally{db.endTransaction()};check(base(db)==rows);db.beginTransaction();try{db.execSQL("DELETE FROM plans");db.execSQL("DELETE FROM rounds");check(findPlan(db,d.date.toString())==null&&find(db,d.date.toString())==null)}finally{db.endTransaction()};check(findPlan(db,d.date.toString())!=null&&find(db,d.date.toString())!=null);return "TEST EUROJACKPOT REUȘIT · bază temporară\n4 × 13 configurații · 520 selecții și 520 controale virtuale · 18 rezultate · CSV 50 · fără duplicate · conflict respins · dovezi identice · rollback verificat · plan salvat înainte de evaluare, fără duplicate · resetare temporară verificată.\nRezultat fictiv. Datele reale nu au fost modificate."}finally{db.close()}
    }
    fun count():Int=synchronized(lock){readableDatabase.rawQuery("SELECT COUNT(*) FROM rounds",null).use{check(it.moveToFirst());it.getInt(0)}}
    fun page(offset:Int):List<String> =synchronized(lock){val result=mutableListOf<String>();readableDatabase.rawQuery("SELECT date FROM rounds ORDER BY date DESC LIMIT 25 OFFSET ?",arrayOf(offset.coerceAtLeast(0).toString())).use{while(it.moveToNext())result.add(it.getString(0))};result}
    fun detail(date:String):JSONObject=synchronized(lock){find(readableDatabase,date)?:error("Rundă indisponibilă")}
    fun totals():Map<Pair<String,String>,Pair<LongArray,LongArray>> = synchronized(lock){val out=linkedMapOf<Pair<String,String>,Pair<LongArray,LongArray>>();readableDatabase.rawQuery("SELECT summary FROM rounds ORDER BY date",null).use{c->while(c.moveToNext()){for(t in objects(JSONArray(c.getString(0)))){val k=t.getString("model") to t.getString("id");val a=out.getOrPut(k){LongArray(18) to LongArray(18)};for(i in 0..17){a.first[i]+=t.getJSONArray("hits").getInt(i).toLong();a.second[i]+=t.getJSONArray("control").getInt(i).toLong()}}}};out}
    fun export():JSONObject=synchronized(lock){val db=readableDatabase;val rs=JSONArray();db.rawQuery("SELECT payload,digest FROM rounds ORDER BY date",null).use{while(it.moveToNext())rs.put(unpack(it.getBlob(0),it.getString(1)))};val plans=JSONArray();db.rawQuery("SELECT payload,digest FROM plans ORDER BY date",null).use{while(it.moveToNext())plans.put(unpack(it.getBlob(0),it.getString(1)))};JSONObject().put("version",EuroCore.VERSION).put("csv",EuroCore.csv(base(db))).put("rounds",rs).put("plans",plans).put("activeModel",activeModel())}
    // Recompute deterministic records from their historical snapshots before accepting an import.
    fun restore(b:JSONObject):String=synchronized(lock){require(b.getString("version")==EuroCore.VERSION);val incoming=EuroCore.parse(b.getString("csv"));EuroCore.validBase(incoming);require(incoming.all(::published));val accepted=objects(b.getJSONArray("rounds")).map{r->val rows=EuroCore.parse(r.getString("base"));val d=EuroCore.parse(r.getString("actual")).single();require(published(d));val expected=record(rows,d);require(expected.toString()==r.toString()){"Dovezi EuroJackpot incompatibile ${d.date}"};expected};val restoredModel=b.optString("activeModel",activeModel());require(restoredModel in (1..4).map{"EJ-0$it"});val plans=b.optJSONArray("plans")?.let(::objects)?:emptyList();val acceptedDates=accepted.map{it.getString("date")}.toSet();for(p in plans){val target=LocalDate.parse(p.getString("date"));val rows=EuroCore.parse(p.getJSONObject("data").getString("base"));validatedPlan(p,rows,target);require(target.toString() in acceptedDates||target==EuroCore.next(incoming.last().date)&&rows==incoming){"Plan fără rundă sau bază activă"};val r=accepted.find{it.getString("date")==target.toString()};if(r!=null)require(r.getString("base")==EuroCore.csv(rows))}
        val db=writableDatabase;db.beginTransaction();try{val old=base(db);val combined=(old+incoming).groupBy{it.date}.map{(_,v)->require(v.distinct().size==1){"Conflict CSV EuroJackpot"};v.first()}.sortedBy{it.date}.takeLast(50);EuroCore.validBase(combined);accepted.forEach{insert(db,it)};plans.forEach{p->val date=p.getString("date");if(find(db,date)!=null||date==EuroCore.next(combined.last().date).toString()&&p.getJSONObject("data").getString("base")==EuroCore.csv(combined))insertPlan(db,p)};setBase(db,combined);db.setTransactionSuccessful();setActiveModel(restoredModel);"EuroJackpot restaurat · ${accepted.size} runde"}finally{db.endTransaction()}}
    private fun cloudMeta(db:SQLiteDatabase):JSONObject {
        val pending=JSONArray();db.rawQuery("SELECT p.payload,p.digest FROM plans p LEFT JOIN rounds r ON p.date=r.date WHERE r.date IS NULL ORDER BY p.date",null).use{c->while(c.moveToNext())pending.put(unpack(c.getBlob(0),c.getString(1)))}
        return JSONObject().put("version",EuroCore.VERSION).put("csv",EuroCore.csv(base(db))).put("rounds",JSONArray()).put("plans",pending).put("activeModel",activeModel())
    }
    fun cloudParts(emit:(CloudPart)->Unit)=synchronized(lock){
        val db=readableDatabase;emit(CloudPart.json("euro-meta",cloudMeta(db)))
        val rows=mutableListOf<Triple<String,String,String>>()
        db.rawQuery("SELECT r.date,r.digest,COALESCE(p.digest,'') FROM rounds r LEFT JOIN plans p ON p.date=r.date ORDER BY r.date",null).use{c->while(c.moveToNext())rows.add(Triple(c.getString(0),c.getString(1),c.getString(2)))}
        for((month,rs) in rows.groupBy{it.first.take(7)}.toSortedMap())emit(CloudPart("euro-$month",hash(rs.joinToString("|")),rs.map{it.first}){
            val rounds=JSONArray();val plans=JSONArray();for((date,_,_) in rs){rounds.put(find(db,date)?:error("Rundă lipsă"));findPlan(db,date)?.let{plans.put(it)}};JSONObject().put("rounds",rounds).put("plans",plans)
        })
    }
    fun cloudImport(key:String,data:JSONObject):Unit=synchronized(lock){
        val db=readableDatabase
        if(key=="euro-meta")restore(data) else {
            val b=cloudMeta(db).put("rounds",data.getJSONArray("rounds")).put("plans",data.getJSONArray("plans"));restore(b)
        };Unit
    }

}
