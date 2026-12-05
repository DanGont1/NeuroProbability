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
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.LocalTime
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal class KenoStore(context:Context):SQLiteOpenHelper(context.applicationContext,"keno-v1.db",null,2){
    private val app=context.applicationContext
    companion object{private val lock=Any();const val SOURCE="https://www.westlotto.de/keno/gewinnzahlen/gewinnzahlen.html"}
    private fun schema(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE active(kind INTEGER PRIMARY KEY CHECK(kind BETWEEN 2 AND 10), csv TEXT NOT NULL)")
        db.execSQL("CREATE TABLE plans(kind INTEGER NOT NULL CHECK(kind BETWEEN 2 AND 10), date TEXT NOT NULL, digest TEXT NOT NULL, payload BLOB NOT NULL, PRIMARY KEY(kind,date))")
        db.execSQL("CREATE TABLE rounds(kind INTEGER NOT NULL CHECK(kind BETWEEN 2 AND 10), date TEXT NOT NULL, digest TEXT NOT NULL, payload BLOB NOT NULL, summary TEXT NOT NULL, PRIMARY KEY(kind,date))")
    }
    override fun onCreate(db:SQLiteDatabase){schema(db);val rows=seed();for(k in 2..10)setBase(db,rows,k)}
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){
        require(oldVersion==1&&newVersion==2){"Versiune SQLite KENO incompatibilă"}
        // SQLiteOpenHelper wraps onUpgrade in a transaction. Preserve exact historical payloads.
        for(t in listOf("active","plans","rounds"))db.execSQL("ALTER TABLE $t RENAME TO legacy_$t")
        schema(db)
        val plans=readAll(db,"legacy_plans");val rounds=readAll(db,"legacy_rounds")
        for(p in plans)insert(db,"plans",p)
        for(r in rounds)insert(db,"rounds",r)
        for(k in 2..10)setBase(db,derivedBase(k,plans,rounds),k)
        for(t in listOf("active","plans","rounds"))db.execSQL("DROP TABLE legacy_$t")
    }
    private fun seed()=app.assets.open("keno_seed.csv").bufferedReader().use{KenoCore.parse(it.readText())}.also(KenoCore::validBase)
    private fun derivedBase(k:Int,plans:List<JSONObject>,rounds:List<JSONObject>):List<KenoDraw>{
        val r=rounds.filter{it.getInt("kind")==k}.maxByOrNull{it.getString("date")}
        val p=plans.filter{it.getInt("kind")==k}.maxByOrNull{it.getString("date")}
        return when{
            p!=null&&(r==null||p.getString("date")>r.getString("date"))->KenoCore.parse(p.getJSONObject("data").getString("base"))
            r!=null->KenoCore.parse(r.getString("base")).drop(1)+KenoCore.parse(r.getString("actual")).single()
            else->seed()
        }.also(KenoCore::validBase)
    }
    private fun setBase(db:SQLiteDatabase,rows:List<KenoDraw>,k:Int=kind()){check(db.insertWithOnConflict("active",null,ContentValues().apply{put("kind",k);put("csv",KenoCore.csv(rows))},SQLiteDatabase.CONFLICT_REPLACE)!=-1L)}
    private fun base(db:SQLiteDatabase,k:Int=kind())=db.rawQuery("SELECT csv FROM active WHERE kind=?",arrayOf(k.toString())).use{check(it.moveToFirst());KenoCore.parse(it.getString(0)).also(KenoCore::validBase)}
    fun archive()=synchronized(lock){base(readableDatabase)}
    private fun readAll(db:SQLiteDatabase,t:String):List<JSONObject>{val a=mutableListOf<JSONObject>();db.rawQuery("SELECT payload,digest FROM $t ORDER BY date",null).use{while(it.moveToNext())a.add(unpack(it.getBlob(0),it.getString(1)))};return a}
    private fun pack(s:String):ByteArray{val o=ByteArrayOutputStream();GZIPOutputStream(o).use{it.write(s.toByteArray(Charsets.UTF_8))};return o.toByteArray()}
    private fun unpack(b:ByteArray,h:String):JSONObject{val s=GZIPInputStream(b.inputStream()).bufferedReader(Charsets.UTF_8).use{it.readText()};require(hash(s)==h){"Dovezi KENO deteriorate"};return JSONObject(s)}
    private fun find(db:SQLiteDatabase,table:String,date:String,k:Int=kind()):JSONObject?=db.rawQuery("SELECT payload,digest FROM $table WHERE date=? AND kind=?",arrayOf(date,k.toString())).use{if(it.moveToFirst())unpack(it.getBlob(0),it.getString(1))else null}
    private fun summary(r:JSONObject)=JSONArray(objects(r.getJSONArray("models")).flatMap{m->objects(m.getJSONArray("trials")).map{t->JSONObject().put("model",m.getString("id")).put("id",t.getString("id")).put("hits",t.getJSONArray("hits")).put("control",t.getJSONArray("control"))}}).toString()
    private fun insert(db:SQLiteDatabase,table:String,p:JSONObject){val date=p.getString("date");val k=p.getInt("kind");val old=find(db,table,date,k);if(old!=null){require(old.toString()==p.toString()){"Conflict KENO $table $date"};return};val s=p.toString();val b=pack(s);val h=hash(s);check(unpack(b,h).toString()==s);db.insertOrThrow(table,null,ContentValues().apply{put("date",date);put("kind",k);put("digest",h);put("payload",b);if(table=="rounds"){put("summary",summary(p))}})}
    private fun info(a:KenoInfo)=JSONObject().put("n",a.n).put("rank",a.rank).put("zone",a.zone).put("f",JSONArray(a.freq)).put("f50",a.f50).put("v",a.v).put("v5",a.v5)
    private fun planData(rows:List<KenoDraw>,target:LocalDate,k:Int,models:List<KenoModel>)=JSONObject().put("version",KenoCore.VERSION).put("date",target.toString()).put("kind",k).put("base",KenoCore.csv(rows)).put("models",JSONArray(models.map{m->JSONObject().put("id",m.id).put("windows",JSONArray(m.windows)).put("info",JSONArray(m.info.map(::info))).put("trials",JSONArray(m.trials.map{t->JSONObject().put("id",t.id).put("weights",JSONArray(t.weights)).put("chosen",JSONArray(t.chosen.map{JSONArray(it)})).put("control",JSONArray(t.control.map{JSONArray(it)}))}))}))
    private fun validatedPlan(p:JSONObject,rows:List<KenoDraw>,target:LocalDate):List<KenoModel>{require(p.getString("date")==target.toString());Instant.parse(p.getString("created"));val k=p.getInt("kind");val ms=KenoCore.plan(rows,target,k);require(p.getJSONObject("data").toString()==planData(rows,target,k,ms).toString()){"Plan KENO incompatibil cu baza"};return ms}
    private fun record(p:JSONObject,d:KenoDraw,models:List<KenoModel>):JSONObject{
        val k=p.getInt("kind");return JSONObject().put("version",KenoCore.VERSION).put("date",d.date.toString()).put("kind",k).put("actual",d.row()).put("created",p.getString("created")).put("base",p.getJSONObject("data").getString("base")).put("models",JSONArray(models.map{m->JSONObject().put("id",m.id).put("windows",JSONArray(m.windows)).put("info",JSONArray(m.info.map(::info))).put("trials",JSONArray(m.trials.map{t->JSONObject().put("id",t.id).put("weights",JSONArray(t.weights)).put("hits",JSONArray(KenoCore.tally(t.chosen,d,k))).put("control",JSONArray(KenoCore.tally(t.control,d,k))).put("chosen",JSONArray(t.chosen.map{JSONArray(it)})).put("controls",JSONArray(t.control.map{JSONArray(it)}))}))}))
    }
    private val prefs get()=app.getSharedPreferences("keno-settings",Context.MODE_PRIVATE)
    fun kind()=prefs.getInt("kind",10).coerceIn(2,10)
    fun setKind(k:Int)=synchronized(lock){require(k in 2..10);check(prefs.edit().putInt("kind",k).commit())}
    fun model()=prefs.getString("model-${kind()}",prefs.getString("model","KN-04"))?.takeIf{it in (1..4).map{n->"KN-0$n"}}?:"KN-04"
    fun setModel(m:String){require(m in (1..4).map{"KN-0$it"});check(prefs.edit().putString("model-${kind()}",m).commit())}
    fun generatePlan():JSONObject=synchronized(lock){val db=writableDatabase;val rows=base(db);val target=KenoCore.next(rows.last().date);find(db,"plans",target.toString())?.let{return@synchronized it};val k=kind();val ms=KenoCore.plan(rows,target,k);val p=JSONObject().put("date",target.toString()).put("created",Instant.now().toString()).put("kind",k).put("data",planData(rows,target,k,ms));insert(db,"plans",p);p}
    fun activePlan():JSONObject?=synchronized(lock){val db=readableDatabase;find(db,"plans",KenoCore.next(base(db).last().date).toString())}
    fun planLabel(date:String,created:String):String=if(Instant.parse(created).isBefore(LocalDate.parse(date).atTime(18,29).atZone(ZoneId.of("Europe/Berlin")).toInstant()))"Plan anterior orei-limită · ceas local" else "RETROSPECTIV · plan fixat după ora-limită"
    private fun published(d:KenoDraw):Boolean{val now=ZonedDateTime.now(ZoneId.of("Europe/Berlin"));return d.date<now.toLocalDate()||d.date==now.toLocalDate()&&now.toLocalTime()>=LocalTime.of(19,10)}
    fun merge(incoming:List<KenoDraw>):String=synchronized(lock){require(incoming.isNotEmpty()&&incoming.all(::published)){"Extragere viitoare / nepublicată"};val db=writableDatabase;db.beginTransaction();try{var rows=base(db);var added=0;for(d in incoming.sortedBy{it.date}){val known=rows.find{it.date==d.date};if(known!=null){require(known==d){"Conflict ${d.date}"};continue};if(d.date<=rows.last().date){find(db,"rounds",d.date.toString())?.let{require(it.getString("actual")==d.row())};continue};require(KenoCore.next(rows.last().date)==d.date){"Lipsește ${KenoCore.next(rows.last().date)}"};require(added==0){"O singură rundă nouă per actualizare"};val p=find(db,"plans",d.date.toString())?:error("Generează mai întâi planul pentru ${d.date}");val ms=validatedPlan(p,rows,d.date);insert(db,"rounds",record(p,d,ms));rows=rows.drop(1)+d;added++};setBase(db,rows);db.setTransactionSuccessful();"$added extrageri noi · CSV 50 · ultima ${rows.last().date} · $added runde Observer"}finally{db.endTransaction()}}
    private fun visible(url:String):String{val c=(URL(url).openConnection() as HttpURLConnection).apply{connectTimeout=12000;readTimeout=18000;setRequestProperty("User-Agent","Mozilla/5.0 NeuroProbability/7.1");useCaches=false};try{require(c.responseCode==200){"HTTP ${c.responseCode}"};val raw=c.inputStream.bufferedReader().use{it.readText()};val clean=raw.replace(Regex("(?is)<(script|style)\\b[^>]*>.*?</\\1\\s*>")," ").replace(Regex("(?is)<[^>]+>")," ");return Html.fromHtml(clean,Html.FROM_HTML_MODE_LEGACY).toString()}finally{c.disconnect()}}
    fun online():String=synchronized(lock){val target=KenoCore.next(base(readableDatabase).last().date);require(activePlan()!=null){"Generează întâi planul pentru $target"};val latest=runCatching{KenoCore.parseOfficial(visible(SOURCE))}.getOrNull();if(latest!=null&&latest.date==target)return@synchronized merge(listOf(latest))+" · WestLotto";val d=runCatching{KenoCore.parseArchive(visible("https://statyr.de/keno/archiv/${target.year}"),target)}.getOrElse{error("Runda $target nu este confirmată online. Importă CSV verificat. ${it.message}")};merge(listOf(d))+" · arhivă secundară Statyr"}
    fun count():Int=synchronized(lock){readableDatabase.rawQuery("SELECT COUNT(*) FROM rounds WHERE kind=?",arrayOf(kind().toString())).use{check(it.moveToFirst());it.getInt(0)}}
    fun page(offset:Int):List<String> = synchronized(lock){val a=mutableListOf<String>();readableDatabase.rawQuery("SELECT date FROM rounds WHERE kind=? ORDER BY date DESC LIMIT 25 OFFSET ?",arrayOf(kind().toString(),offset.coerceAtLeast(0).toString())).use{while(it.moveToNext())a.add(it.getString(0))};a}
    fun detail(date:String)=synchronized(lock){find(readableDatabase,"rounds",date)?:error("Rundă indisponibilă")}
    fun totals(k:Int):Map<Pair<String,String>,Pair<LongArray,LongArray>> = synchronized(lock){require(k in 2..10);val out=linkedMapOf<Pair<String,String>,Pair<LongArray,LongArray>>();readableDatabase.rawQuery("SELECT summary FROM rounds WHERE kind=? ORDER BY date",arrayOf(k.toString())).use{c->while(c.moveToNext())for(t in objects(JSONArray(c.getString(0)))){val a=out.getOrPut(t.getString("model") to t.getString("id")){LongArray(k+1) to LongArray(k+1)};for(i in 0..k){a.first[i]+=t.getJSONArray("hits").getInt(i).toLong();a.second[i]+=t.getJSONArray("control").getInt(i).toLong()}}};out}
    fun export():JSONObject=synchronized(lock){
        val db=readableDatabase;val bases=JSONObject();val settings=JSONObject()
        for(k in 2..10){bases.put(k.toString(),KenoCore.csv(base(db,k)));settings.put(k.toString(),prefs.getString("model-$k",prefs.getString("model","KN-04")))}
        JSONObject().put("version",KenoCore.VERSION).put("storageSchema",2).put("csv",KenoCore.csv(base(db))).put("bases",bases).put("kind",kind()).put("model",model()).put("modelsByKind",settings).put("plans",JSONArray(readAll(db,"plans"))).put("rounds",JSONArray(readAll(db,"rounds")))
    }
    fun restore(b:JSONObject):String=synchronized(lock){
        require(b.getString("version")==KenoCore.VERSION)
        val k=b.getInt("kind");val m=b.getString("model");val validModels=(1..4).map{"KN-0$it"};require(k in 2..10&&m in validModels)
        val plans=objects(b.getJSONArray("plans"));val rounds=objects(b.getJSONArray("rounds"));fun key(p:JSONObject)=p.getInt("kind") to p.getString("date")
        val byKey=plans.associateBy(::key);require(byKey.size==plans.size&&rounds.map(::key).distinct().size==rounds.size)
        val actuals=rounds.groupBy{it.getString("date")};require(actuals.values.all{v->v.map{it.getString("actual")}.distinct().size==1})
        val bases=(2..10).associateWith{n->(b.optJSONObject("bases")?.optString(n.toString())?.takeIf{it.isNotBlank()}?.let(KenoCore::parse)?:derivedBase(n,plans,rounds)).also{KenoCore.validBase(it);require(it.all(::published))}}
        val resultKeys=rounds.map(::key).toSet();val modelsByKind=b.optJSONObject("modelsByKind")
        for(n in 2..10)require((modelsByKind?.optString(n.toString(),m)?:m) in validModels)
        for(p in plans){val (n,date)=key(p);require(n in 2..10);val target=LocalDate.parse(date);val rows=KenoCore.parse(p.getJSONObject("data").getString("base"));validatedPlan(p,rows,target);require(key(p) in resultKeys||target==KenoCore.next(bases.getValue(n).last().date)&&rows==bases.getValue(n))}
        for(r in rounds){val d=KenoCore.parse(r.getString("actual")).single();require(published(d));val p=byKey.getValue(key(r));val rows=KenoCore.parse(p.getJSONObject("data").getString("base"));require(record(p,d,validatedPlan(p,rows,d.date)).toString()==r.toString()){"Dovezi KENO incompatibile"}}
        val db=writableDatabase;db.beginTransaction();try{
            for(n in 2..10){
                val local=base(db,n);val other=bases.getValue(n);val common=(local+other).groupBy{it.date};require(common.values.all{it.distinct().size==1}){"Conflict CSV KENO $n"}
                val next=if(other.last().date>local.last().date)other else local
                val pending=find(db,"plans",KenoCore.next(local.last().date).toString(),n)
                if(pending!=null&&next!=local)require(rounds.any{key(it)==key(pending)}&&byKey.getValue(key(pending)).toString()==pending.toString()){"Plan local KENO $n nefinalizat; verifică-l înainte de restore"}
                val importedPending=plans.filter{it.getInt("kind")==n&&key(it) !in resultKeys}
                for(p in importedPending)require(find(db,"rounds",p.getString("date"),n)!=null||KenoCore.next(next.last().date).toString()==p.getString("date")&&KenoCore.csv(next)==p.getJSONObject("data").getString("base")){"Plan importat KENO $n incompatibil cu baza locală"}
                setBase(db,next,n)
            }
            for(r in rounds)insert(db,"rounds",r);for(p in plans)insert(db,"plans",p)
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
        val edit=prefs.edit().putInt("kind",k);for(n in 2..10)edit.putString("model-$n",modelsByKind?.optString(n.toString(),m)?:m);check(edit.commit());"KENO restaurat · ${rounds.size} runde · 9 baze separate"
    }
    // Execute the same upgrade path on an isolated SQLite database.
    private fun migrationSelfTest(rows:List<KenoDraw>,p:JSONObject,r:JSONObject,d:KenoDraw){
        val db=SQLiteDatabase.create(null)
        try{
            db.execSQL("CREATE TABLE active(id INTEGER PRIMARY KEY CHECK(id=1), csv TEXT NOT NULL)")
            db.execSQL("CREATE TABLE plans(date TEXT PRIMARY KEY, digest TEXT NOT NULL, payload BLOB NOT NULL)")
            db.execSQL("CREATE TABLE rounds(date TEXT PRIMARY KEY, kind INTEGER NOT NULL, digest TEXT NOT NULL, payload BLOB NOT NULL, summary TEXT NOT NULL)")
            db.execSQL("CREATE INDEX rounds_kind ON rounds(kind,date)")
            db.insertOrThrow("active",null,ContentValues().apply{put("id",1);put("csv",KenoCore.csv(rows.drop(1)+d))})
            for((table,obj) in listOf("plans" to p,"rounds" to r)){
                val raw=obj.toString()
                db.insertOrThrow(table,null,ContentValues().apply{put("date",obj.getString("date"));put("digest",hash(raw));put("payload",pack(raw));if(table=="rounds"){put("kind",10);put("summary",summary(obj))}})
            }
            db.beginTransaction();try{onUpgrade(db,1,2);db.setTransactionSuccessful()}finally{db.endTransaction()}
            check(base(db,10)==rows.drop(1)+d)
            for(k in 2..9)check(base(db,k)==rows)
            check(find(db,"plans",d.date.toString(),10)!!.toString()==p.toString())
            check(find(db,"rounds",d.date.toString(),10)!!.toString()==r.toString())
            check(find(db,"rounds",d.date.toString(),5)==null)
        }finally{db.close()}
    }
    fun selfTest():String{val rows=seed();val k=10;val d=KenoDraw(KenoCore.next(rows.last().date),(1..20).toList());val ms=KenoCore.plan(rows,d.date,k);val p=JSONObject().put("date",d.date.toString()).put("created",Instant.now().toString()).put("kind",k).put("data",planData(rows,d.date,k,ms));val r=record(p,d,ms);migrationSelfTest(rows,p,r,d);val db=SQLiteDatabase.create(null);try{schema(db);for(n in 2..10)setBase(db,rows,n);val ms5=KenoCore.plan(rows,d.date,5);val p5=JSONObject().put("date",d.date.toString()).put("created",p.getString("created")).put("kind",5).put("data",planData(rows,d.date,5,ms5));insert(db,"plans",p5);insert(db,"plans",p);insert(db,"plans",p);check(validatedPlan(find(db,"plans",d.date.toString(),10)!!,rows,d.date)==ms);insert(db,"rounds",r);insert(db,"rounds",r);check(find(db,"rounds",d.date.toString(),10)!!.toString()==r.toString());check(runCatching{insert(db,"rounds",JSONObject(r.toString()).put("actual","CONFLICT"))}.isFailure);check(objects(JSONArray(summary(r))).size==52);check(find(db,"plans",d.date.toString(),5)!!.toString()==p5.toString());setBase(db,rows.drop(1)+d,10);check(base(db,10).last()==d&&base(db,5)==rows);insert(db,"rounds",record(p5,d,ms5));check(find(db,"rounds",d.date.toString(),5)!!.getInt("kind")==5);db.beginTransaction();try{setBase(db,rows.drop(1)+d,5)}finally{db.endTransaction()};check(base(db,5)==rows);return "TEST KENO REUȘIT · migrare v1→v2 verificată · 9 baze independente · aceeași dată pentru tipurile 5 și 10 · bază temporară · 52 configurații · 520 selecții și 520 controale · CSV 50 · fără duplicate · conflict respins · dovezi identice · rollback verificat. Date reale nemodificate."}finally{db.close()}}
    private fun cloudMeta(db:SQLiteDatabase):JSONObject {
        val bases=JSONObject();val settings=JSONObject();val pending=JSONArray()
        for(k in 2..10){bases.put(k.toString(),KenoCore.csv(base(db,k)));settings.put(k.toString(),prefs.getString("model-$k",prefs.getString("model","KN-04")))}
        db.rawQuery("SELECT p.payload,p.digest FROM plans p LEFT JOIN rounds r ON p.kind=r.kind AND p.date=r.date WHERE r.date IS NULL ORDER BY p.kind,p.date",null).use{c->while(c.moveToNext())pending.put(unpack(c.getBlob(0),c.getString(1)))}
        return JSONObject().put("version",KenoCore.VERSION).put("storageSchema",2).put("csv",KenoCore.csv(base(db))).put("bases",bases).put("kind",kind()).put("model",model()).put("modelsByKind",settings).put("plans",pending).put("rounds",JSONArray())
    }
    fun cloudParts(emit:(CloudPart)->Unit)=synchronized(lock){
        val db=readableDatabase;emit(CloudPart.json("keno-meta",cloudMeta(db)))
        for(k in 2..10){
            val rows=mutableListOf<Triple<String,String,String>>()
            db.rawQuery("SELECT r.date,r.digest,COALESCE(p.digest,'') FROM rounds r LEFT JOIN plans p ON p.kind=r.kind AND p.date=r.date WHERE r.kind=? ORDER BY r.date",arrayOf(k.toString())).use{c->while(c.moveToNext())rows.add(Triple(c.getString(0),c.getString(1),c.getString(2)))}
            for((month,rs) in rows.groupBy{it.first.take(7)}.toSortedMap())emit(CloudPart("keno-$k-$month",hash(rs.joinToString("|")),rs.map{it.first}){
                val rounds=JSONArray();val plans=JSONArray();for((date,_,_) in rs){rounds.put(find(db,"rounds",date,k)?:error("Rundă lipsă"));plans.put(find(db,"plans",date,k)?:error("Plan lipsă"))};JSONObject().put("rounds",rounds).put("plans",plans)
            })
        }
    }
    fun cloudImport(key:String,data:JSONObject):Unit=synchronized(lock){
        val db=readableDatabase
        if(key=="keno-meta"){
            // Include any previously imported history that settles a local pending plan.
            val rounds=data.getJSONArray("rounds");val plans=data.getJSONArray("plans")
            for(k in 2..10){val date=KenoCore.next(base(db,k).last().date).toString();val p=find(db,"plans",date,k);val r=find(db,"rounds",date,k);val newer=KenoCore.parse(data.getJSONObject("bases").getString(k.toString())).last().date>base(db,k).last().date
                if(p!=null&&r!=null&&newer){rounds.put(r);plans.put(p)}
            }
            restore(data)
        }else {
            // Preserve all current bases while importing historical, settled pairs.
            val b=cloudMeta(db).put("rounds",data.getJSONArray("rounds")).put("plans",data.getJSONArray("plans"));restore(b)
        };Unit
    }

}
