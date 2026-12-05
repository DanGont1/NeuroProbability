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
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal class EuroStore(context:Context):SQLiteOpenHelper(context.applicationContext,"eurojackpot-v1.db",null,1){
    private val app=context.applicationContext
    companion object {private val lock=Any();const val SOURCE="https://www.westlotto.de/eurojackpot/gewinnzahlen/gewinnzahlen.html"}
    private fun schema(db:SQLiteDatabase){db.execSQL("CREATE TABLE active (id INTEGER PRIMARY KEY CHECK(id=1), csv TEXT NOT NULL)");db.execSQL("CREATE TABLE rounds (date TEXT PRIMARY KEY, digest TEXT NOT NULL, payload BLOB NOT NULL, summary TEXT NOT NULL)")}
    override fun onCreate(db:SQLiteDatabase){schema(db);val seed=app.assets.open("euro_seed.csv").bufferedReader().use{it.readText()};setBase(db,EuroCore.parse(seed))}
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){error("Migrare EuroJackpot neimplementată")}
    private fun setBase(db:SQLiteDatabase,rows:List<EuroDraw>){val v=ContentValues().apply{put("id",1);put("csv",EuroCore.csv(rows))};db.insertWithOnConflict("active",null,v,SQLiteDatabase.CONFLICT_REPLACE).also{check(it!=-1L)}}
    private fun base(db:SQLiteDatabase)=db.rawQuery("SELECT csv FROM active WHERE id=1",null).use{check(it.moveToFirst());EuroCore.parse(it.getString(0)).also(EuroCore::validBase)}
    fun archive()=synchronized(lock){base(readableDatabase)}
    private fun pack(s:String):ByteArray {val o=ByteArrayOutputStream();GZIPOutputStream(o).use{it.write(s.toByteArray(Charsets.UTF_8))};return o.toByteArray()}
    private fun unpack(b:ByteArray,h:String):JSONObject {val s=GZIPInputStream(b.inputStream()).bufferedReader(Charsets.UTF_8).use{it.readText()};require(hash(s)==h){"Dovezi EuroJackpot deteriorate"};return JSONObject(s)}
    private fun info(a:EuroInfo)=JSONObject().put("n",a.n).put("rank",a.rank).put("zone",a.zone).put("f",JSONArray(a.freq)).put("f50",a.f50).put("v",a.v).put("v5",a.v5)
    private fun record(base:List<EuroDraw>,d:EuroDraw):JSONObject {
        val ms=EuroCore.evaluate(base,d);return JSONObject().put("version",EuroCore.VERSION).put("date",d.date.toString()).put("actual",d.row()).put("base",EuroCore.csv(base)).put("mode","RETROSPECTIV").put("models",JSONArray(ms.map{m->JSONObject().put("id",m.id).put("windows",JSONArray(m.windows)).put("main",JSONArray(m.main.map(::info))).put("extra",JSONArray(m.extra.map(::info))).put("trials",JSONArray(m.trials.map{t->JSONObject().put("id",t.id).put("weights",JSONArray(t.weights)).put("hits",JSONArray(t.hits)).put("control",JSONArray(t.control)).put("evidence",JSONArray(t.evidence)).put("controls",JSONArray(t.controls))}))}))
    }
    private fun summary(r:JSONObject)=JSONArray(objects(r.getJSONArray("models")).flatMap{m->objects(m.getJSONArray("trials")).map{t->JSONObject().put("model",m.getString("id")).put("id",t.getString("id")).put("hits",t.getJSONArray("hits")).put("control",t.getJSONArray("control"))}}).toString()
    private fun find(db:SQLiteDatabase,date:String)=db.rawQuery("SELECT payload,digest FROM rounds WHERE date=?",arrayOf(date)).use{if(it.moveToFirst())unpack(it.getBlob(0),it.getString(1))else null}
    private fun insert(db:SQLiteDatabase,r:JSONObject){val date=r.getString("date");val old=find(db,date);if(old!=null){require(old.toString()==r.toString()){"Conflict Observer EuroJackpot $date"};return};val s=r.toString();val b=pack(s);val digest=hash(s);check(unpack(b,digest).toString()==s);db.insertOrThrow("rounds",null,ContentValues().apply{put("date",date);put("digest",digest);put("payload",b);put("summary",summary(r))})}
    private fun published(d:EuroDraw):Boolean {val now=ZonedDateTime.now(ZoneId.of("Europe/Berlin"));return d.date<now.toLocalDate()||d.date==now.toLocalDate()&&now.hour>=20}
    fun merge(incoming:List<EuroDraw>):String=synchronized(lock){
        require(incoming.isNotEmpty()&&incoming.all(::published)){"Date viitoare sau extragere încă nepublicată"};val db=writableDatabase;db.beginTransaction();try{var rows=base(db);var added=0
            for(d in incoming.sortedBy{it.date}){val known=rows.find{it.date==d.date};if(known!=null){require(known==d){"Conflict ${d.date}"};continue};if(d.date<=rows.last().date){val old=find(db,d.date.toString());if(old!=null)require(old.getString("actual")==d.row());continue};require(EuroCore.next(rows.last().date)==d.date){"Lipsește ${EuroCore.next(rows.last().date)}; importă CSV în ordine"};insert(db,record(rows,d));rows=rows.drop(1)+d;added++};setBase(db,rows);db.setTransactionSuccessful();"$added extrageri noi · CSV 50 · ultima ${rows.last().date} · $added runde Observer retrospective"
        }finally{db.endTransaction()}}
    private fun visible(url:String):String {
        val c=(URL(url).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=18000;setRequestProperty("User-Agent","Mozilla/5.0 NeuroProbability/7.0");useCaches=false}
        try{require(c.responseCode==200){"HTTP ${c.responseCode}"};val raw=c.inputStream.bufferedReader().use{it.readText()};val clean=raw.replace(Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>")," ").replace(Regex("(?is)<[^>]+>")," ");return Html.fromHtml(clean,Html.FROM_HTML_MODE_LEGACY).toString()}finally{c.disconnect()}
    }
    fun online():String=synchronized(lock){
        val rows=base(readableDatabase);val target=EuroCore.next(rows.last().date)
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
        try{schema(db);setBase(db,rows);check(base(db)==rows);insert(db,r);insert(db,r);check(find(db,d.date.toString())?.toString()==r.toString());check(db.rawQuery("SELECT COUNT(*) FROM rounds",null).use{check(it.moveToFirst());it.getInt(0)}==1);check(runCatching{insert(db,JSONObject(r.toString()).put("actual","CONFLICT"))}.isFailure);check(find(db,d.date.toString())?.toString()==r.toString());val m=objects(r.getJSONArray("models"));check(m.size==4&&m.all{it.getJSONArray("trials").length()==13});for(t in m.flatMap{objects(it.getJSONArray("trials"))})check(ints(t.getJSONArray("hits")).sum()==10&&ints(t.getJSONArray("control")).sum()==10);check(objects(JSONArray(summary(r))).size==52);db.beginTransaction();try{setBase(db,rows.drop(1)+d)}finally{db.endTransaction()};check(base(db)==rows);return "TEST EUROJACKPOT REUȘIT · bază temporară\n4 × 13 configurații · 520 selecții și 520 controale virtuale · 18 rezultate · CSV 50 · fără duplicate · conflict respins · dovezi identice · rollback verificat.\nRezultat fictiv. Datele reale nu au fost modificate."}finally{db.close()}
    }
    fun count():Int=synchronized(lock){readableDatabase.rawQuery("SELECT COUNT(*) FROM rounds",null).use{check(it.moveToFirst());it.getInt(0)}}
    fun page(offset:Int):List<String> =synchronized(lock){val result=mutableListOf<String>();readableDatabase.rawQuery("SELECT date FROM rounds ORDER BY date DESC LIMIT 25 OFFSET ?",arrayOf(offset.coerceAtLeast(0).toString())).use{while(it.moveToNext())result.add(it.getString(0))};result}
    fun detail(date:String):JSONObject=synchronized(lock){find(readableDatabase,date)?:error("Rundă indisponibilă")}
    fun totals():Map<Pair<String,String>,Pair<LongArray,LongArray>> = synchronized(lock){val out=linkedMapOf<Pair<String,String>,Pair<LongArray,LongArray>>();readableDatabase.rawQuery("SELECT summary FROM rounds ORDER BY date",null).use{c->while(c.moveToNext()){for(t in objects(JSONArray(c.getString(0)))){val k=t.getString("model") to t.getString("id");val a=out.getOrPut(k){LongArray(18) to LongArray(18)};for(i in 0..17){a.first[i]+=t.getJSONArray("hits").getInt(i).toLong();a.second[i]+=t.getJSONArray("control").getInt(i).toLong()}}}};out}
    fun export():JSONObject=synchronized(lock){val db=readableDatabase;val rs=JSONArray();db.rawQuery("SELECT payload,digest FROM rounds ORDER BY date",null).use{while(it.moveToNext())rs.put(unpack(it.getBlob(0),it.getString(1)))};JSONObject().put("version",EuroCore.VERSION).put("csv",EuroCore.csv(base(db))).put("rounds",rs)}
    // Recompute deterministic records from their historical snapshots before accepting an import.
    fun restore(b:JSONObject):String=synchronized(lock){require(b.getString("version")==EuroCore.VERSION);val incoming=EuroCore.parse(b.getString("csv"));EuroCore.validBase(incoming);require(incoming.all(::published));val accepted=objects(b.getJSONArray("rounds")).map{r->val rows=EuroCore.parse(r.getString("base"));val d=EuroCore.parse(r.getString("actual")).single();require(published(d));val expected=record(rows,d);require(expected.toString()==r.toString()){"Dovezi EuroJackpot incompatibile ${d.date}"};expected};val db=writableDatabase;db.beginTransaction();try{val old=base(db);val combined=(old+incoming).groupBy{it.date}.map{(_,v)->require(v.distinct().size==1){"Conflict CSV EuroJackpot"};v.first()}.sortedBy{it.date}.takeLast(50);EuroCore.validBase(combined);accepted.forEach{insert(db,it)};setBase(db,combined);db.setTransactionSuccessful();"EuroJackpot restaurat · ${accepted.size} runde"}finally{db.endTransaction()}}
}
