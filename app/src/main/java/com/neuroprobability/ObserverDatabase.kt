package com.neuroprobability

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class ObserverRoundHeader(val round:String,val complete:Boolean)
internal data class ObserverPage(val total:Int,val complete:Int,val offset:Int,val rows:List<ObserverRoundHeader>)
internal class ObserverTrialTotal(size:Int) {
    val hits=LongArray(size); val control=LongArray(size); var favorable=0L
}
internal class ObserverAggregate(val total:Int,val complete:Int,val categories:List<String>) {
    val trials=linkedMapOf<Pair<String,String>,ObserverTrialTotal>()
    val shapes=linkedMapOf<String,MutableMap<String,Long>>()
    fun add(summary:JSONObject) {
        require(ObserverLedger.texts(summary.getJSONArray("categories"))==categories)
        for(m in ObserverLedger.models(summary)) {
            val model=m.getString("model"); val shape=m.getString("structure")
            val s=shapes.getOrPut(model){linkedMapOf()};s[shape]=(s[shape]?:0L)+1L
            for(t in ObserverLedger.trials(m)) {
                val a=ints(t.getJSONArray("hits"));val b=ints(t.getJSONArray("control"))
                require(a.size==categories.size&&b.size==categories.size)
                val total=trials.getOrPut(model to t.getString("id")){ObserverTrialTotal(categories.size)}
                for(i in a.indices){total.hits[i]+=a[i].toLong();total.control[i]+=b[i].toLong()}
                if(a.sum()>0)total.favorable++
            }
        }
    }
}

// One compressed, checksummed evidence record per game and date. The legacy JSON is only
// used during migration/import/export, never loaded for ordinary Observer navigation.
internal class ObserverDatabase private constructor(context:Context):SQLiteOpenHelper(context,"observer-v1.db",null,1) {
    companion object {
        const val LEGACY="observerV1"
        const val PAGE_SIZE=25
        @Volatile private var instance:ObserverDatabase?=null
        fun get(context:Context):ObserverDatabase = instance?:synchronized(this){instance?:ObserverDatabase(context.applicationContext).also{instance=it}}
        private fun schema(db:SQLiteDatabase){
            db.execSQL("CREATE TABLE rounds (game TEXT NOT NULL, round TEXT NOT NULL, complete INTEGER NOT NULL CHECK(complete IN (0,1)), checksum TEXT NOT NULL, payload BLOB NOT NULL, summary TEXT NOT NULL, PRIMARY KEY(game,round))")
            db.execSQL("CREATE INDEX rounds_complete ON rounds(game,complete,round)")
        }
        private fun pack(s:String):ByteArray {val out=ByteArrayOutputStream();GZIPOutputStream(out).use{it.write(s.toByteArray(Charsets.UTF_8))};return out.toByteArray()}
        private fun unpack(bytes:ByteArray):String=GZIPInputStream(bytes.inputStream()).bufferedReader(Charsets.UTF_8).use{it.readText()}
        private fun checked(bytes:ByteArray,checksum:String):JSONObject {val s=unpack(bytes);require(hash(s)==checksum){"Observer: dovezi deteriorate"};return JSONObject(s)}
        private fun summary(r:JSONObject):String {
            if(!ObserverLedger.complete(r))return "{}"
            return JSONObject().put("categories",r.getJSONArray("categories")).put("models",JSONArray(ObserverLedger.models(r).map{m->
                JSONObject().put("model",m.getString("model")).put("structure",m.getString("structure")).put("trials",JSONArray(ObserverLedger.trials(m).map{t->JSONObject().put("id",t.getString("id")).put("hits",t.getJSONArray("hits")).put("control",t.getJSONArray("control"))}))
            })).toString()
        }
        private fun find(db:SQLiteDatabase,game:String,round:String):JSONObject?=db.rawQuery("SELECT payload,checksum FROM rounds WHERE game=? AND round=?",arrayOf(game,round)).use{c->if(c.moveToFirst())checked(c.getBlob(0),c.getString(1))else null}
        private fun has(db:SQLiteDatabase,game:String,round:String):Boolean=db.rawQuery("SELECT 1 FROM rounds WHERE game=? AND round=?",arrayOf(game,round)).use{it.moveToFirst()}
        private fun insert(db:SQLiteDatabase,r:JSONObject,strict:Boolean):Boolean {
            val game=r.getString("game");val round=r.getString("round");LocalDate.parse(round)
            require(game=="DE"&&r.getString("version")==ObserverDesign.VERSION){"Observer: protocol incompatibil"}
            if(has(db,game,round)) {
                if(strict)require(find(db,game,round)?.toString()==r.toString()){"Observer: conflict de migrare $game / $round"}
                return false
            }
            val raw=r.toString();val packed=pack(raw);val sum=hash(raw)
            require(unpack(packed)==raw){"Observer: compresie invalidă"}
            val v=ContentValues().apply{put("game",game);put("round",round);put("complete",if(ObserverLedger.complete(r))1 else 0);put("checksum",sum);put("payload",packed);put("summary",summary(r))}
            db.insertOrThrow("rounds",null,v)
            return true
        }
        private fun transfer(db:SQLiteDatabase,book:JSONObject,strict:Boolean):Int {
            var count=0;db.beginTransaction()
            try {
                for(key in book.keys().asSequence()) {
                    val r=book.getJSONObject(key);require(key=="${r.getString("game")}|${r.getString("round")}"){"Observer: cheie de rundă invalidă"}
                    if(insert(db,r,strict))count++
                    if(strict)require(find(db,r.getString("game"),r.getString("round"))?.toString()==r.toString()){"Observer: verificare migrare eșuată"}
                }
                db.setTransactionSuccessful()
            }finally{db.endTransaction()}
            return count
        }
        private fun header(db:SQLiteDatabase,game:String):Pair<Int,Int> = db.rawQuery("SELECT COUNT(*),COALESCE(SUM(complete),0) FROM rounds WHERE game=?",arrayOf(game)).use{c->check(c.moveToFirst());c.getInt(0) to c.getInt(1)}
        private fun page(db:SQLiteDatabase,game:String,offset:Int):ObserverPage {
            val (total,complete)=header(db,game);val start=offset.coerceIn(0,if(total==0)0 else ((total-1)/PAGE_SIZE)*PAGE_SIZE)
            val rows=mutableListOf<ObserverRoundHeader>()
            db.rawQuery("SELECT round,complete FROM rounds WHERE game=? ORDER BY round DESC LIMIT ? OFFSET ?",arrayOf(game,PAGE_SIZE.toString(),start.toString())).use{c->while(c.moveToNext())rows.add(ObserverRoundHeader(c.getString(0),c.getInt(1)==1))}
            return ObserverPage(total,complete,start,rows)
        }
        private fun aggregate(db:SQLiteDatabase,game:String,categories:List<String>):ObserverAggregate {
            val (total,complete)=header(db,game);val a=ObserverAggregate(total,complete,categories)
            db.rawQuery("SELECT summary FROM rounds WHERE game=? AND complete=1 ORDER BY round",arrayOf(game)).use{c->while(c.moveToNext())a.add(JSONObject(c.getString(0)))}
            return a
        }
        private fun export(db:SQLiteDatabase,game:String):JSONObject {
            val out=JSONObject();db.rawQuery("SELECT round,payload,checksum FROM rounds WHERE game=? ORDER BY round",arrayOf(game)).use{c->while(c.moveToNext())out.put("$game|${c.getString(0)}",checked(c.getBlob(1),c.getString(2)))};return out
        }
        // Exercises the same schema/migration/checksum/page/export/aggregation on a temporary database.
        fun selfTest(base:List<Draw>):String {
            val legacy=JSONObject();val r=Draw(DrawArchive.next(base.last().date),(1..6).toList(),0)
            ObserverLedger.capture(legacy,base,listOf(r));val book=legacy.getJSONObject(LEGACY)
            val full=ObserverLedger.records(legacy,"DE").single();check(ObserverLedger.complete(full)){full.optString("error","Evaluare sintetică incompletă")}
            val db=SQLiteDatabase.create(null)
            try {
                schema(db);check(transfer(db,book,true)==1);check(transfer(db,book,true)==0)
                check(export(db,"DE").toString()==book.toString());check(find(db,"DE",r.date.toString())?.toString()==full.toString())
                val a=aggregate(db,"DE",ObserverCore.categories);check(a.complete==1&&a.trials.size==52)
                for(p in Config.presets)for((id,_)in ObserverDesign.variants()){
                    val (h,c)=ObserverLedger.totals(listOf(full),p.model,id);val t=a.trials.getValue(p.model to id)
                    check(t.hits.toList()==h.map{it.toLong()}&&t.control.toList()==c.map{it.toLong()})
                }
                val bad=JSONObject(full.toString()).put("actual","CONFLICT TEST");check(runCatching{transfer(db,JSONObject().put("DE|${r.date}",bad),true)}.isFailure)
                check(export(db,"DE").toString()==book.toString());check(page(db,"DE",0).rows.single().complete)
                val more=JSONObject();for(i in 1..26){val date=r.date.plusDays(i.toLong());val error=JSONObject().put("version",ObserverDesign.VERSION).put("game","DE").put("round",date.toString()).put("error","TEST");more.put("DE|$date",error)}
                check(transfer(db,more,true)==26);check(page(db,"DE",0).rows.size==25);check(page(db,"DE",25).rows.size==2);check(aggregate(db,"DE",ObserverCore.categories).complete==1)
                return "TEST SQLite REUȘIT · bază temporară\nMigrare repetată fără duplicate; conflict respins; dovezi identice la export; 52 totaluri identice; 27 runde paginate 25+2; runde incomplete excluse.\nDatele reale nu au fost modificate."
            }finally{db.close()}
        }
    }
    override fun onCreate(db:SQLiteDatabase)=schema(db)
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){error("Migrarea bazei Observer nu este implementată pentru $oldVersion → $newVersion")}
    fun migrate(book:JSONObject):Int=transfer(writableDatabase,book,true)
    fun contains(game:String,round:String)=has(readableDatabase,game,round)
    fun save(r:JSONObject)=insert(writableDatabase,r,false)
    fun page(game:String,offset:Int)=page(readableDatabase,game,offset)
    fun detail(game:String,round:String)=find(readableDatabase,game,round)?:error("Runda Observer nu există")
    fun aggregate(game:String,categories:List<String>)=aggregate(readableDatabase,game,categories)
    fun export(game:String)=export(readableDatabase,game)
    fun restore(ledger:JSONObject):Int {
        val src=ledger.optJSONObject(LEGACY)?:return 0;val accepted=JSONObject()
        ObserverLedger.restore(accepted,ledger,setOf("DE"))
        val book=accepted.optJSONObject(LEGACY)?:JSONObject()
        // Existing records never get overwritten. Do not silently drop malformed new entries.
        for(k in src.keys().asSequence()) {
            val r=src.optJSONObject(k)?:error("Observer: înregistrare backup invalidă: $k")
            require(book.has(k)||contains(r.getString("game"),r.getString("round"))){"Observer: înregistrare backup invalidă: $k"}
        }
        return transfer(writableDatabase,book,false)
    }
    fun cloudParts(emit:(CloudPart)->Unit){
        val db=readableDatabase
        val rows=mutableListOf<Pair<String,String>>()
        db.rawQuery("SELECT round,checksum FROM rounds WHERE game='DE' ORDER BY round",null).use{c->while(c.moveToNext())rows.add(c.getString(0) to c.getString(1))}
        for((month,rs) in rows.groupBy{it.first.take(7)}.toSortedMap()){
            emit(CloudPart("lotto-observer-$month",hash(rs.joinToString("|")),rs.map{it.first}){
                val book=JSONObject();for((date,_) in rs)book.put("DE|$date",detail("DE",date));JSONObject().put("records",book)
            })
        }
    }

}
