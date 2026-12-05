package com.neuroprobability

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

// Separate, append-only experimental metadata. Never read by the production engines.
internal object ObserverLedger {
    private const val KEY="observerV1"
    private fun book(root:JSONObject)=root.optJSONObject(KEY)?:JSONObject().also{root.put(KEY,it)}
    fun records(root:JSONObject,game:String):List<JSONObject>{val b=root.optJSONObject(KEY)?:return emptyList();return b.keys().asSequence().mapNotNull{b.optJSONObject(it)}.filter{it.optString("game")==game}.sortedByDescending{it.getString("round")}.toList()}
    private fun id(game:String,round:String)="$game|$round"
    private fun buildRecord(game:String,round:String,first:String,last:String,csv:String,cats:List<String>,actual:String,work:()->List<ObserverModel>):JSONObject{
        val r=JSONObject().put("version",ObserverDesign.VERSION).put("game",game).put("round",round).put("baseFirst",first).put("baseLast",last).put("baseHash",hash(csv)).put("baseCsv",csv).put("recorded",Instant.now().toString()).put("mode","RETROSPECTIV · protocol fix").put("actual",actual).put("categories",JSONArray(cats)).put("count",10).put("candidates",2500).put("overlap",3)
        try{val m=work();require(m.size==4);r.put("models",JSONArray(m.map{model->JSONObject().put("model",model.model).put("windows",JSONArray(model.windows)).put("observed",JSONArray(model.observed)).put("structure",model.structure).put("analysis",JSONArray(model.analysis)).put("trials",JSONArray(model.trials.map{t->JSONObject().put("id",t.id).put("weights",JSONArray(t.weights)).put("hits",JSONArray(t.hits)).put("control",JSONArray(t.control)).put("evidence",JSONArray(t.evidence)).put("complete",t.complete)}))}))}
        catch(e:Exception){r.put("error",e.message?:"Evaluare indisponibilă")}
        return r
    }
    fun models(r:JSONObject):List<JSONObject> = r.optJSONArray("models")?.let{List(it.length()){i->it.getJSONObject(i)}}?:emptyList()
    fun trials(m:JSONObject):List<JSONObject>{val a=m.getJSONArray("trials");return List(a.length()){a.getJSONObject(it)}}
    fun texts(a:JSONArray)=List(a.length()){a.getString(it)}
    fun complete(r:JSONObject):Boolean=runCatching{!r.has("error")&&models(r).size==4&&models(r).all{m->trials(m).size==13&&trials(m).all{it.getBoolean("complete")}}}.getOrDefault(false)
    // Backups are read-only evidence: restore only missing, versioned records; no existing data is replaced.
    fun restore(dest:JSONObject,source:JSONObject,allowed:Set<String>){
        val src=source.optJSONObject(KEY)?:return;val dst=book(dest)
        for(k in src.keys().asSequence()){
            if(dst.has(k))continue;val r=src.optJSONObject(k)?:continue
            val valid=runCatching{val g=r.getString("game");val round=r.getString("round");val cats=texts(r.getJSONArray("categories"));require(g in allowed&&k==id(g,round)&&r.getString("version")==ObserverDesign.VERSION&&r.getString("baseHash")==hash(r.getString("baseCsv")));validateBase(g,r);Instant.parse(r.getString("recorded"));require(r.getInt("count")==10&&r.getInt("candidates")==2500&&r.getInt("overlap")==3);require(cats==expectedCategories(g));if(!r.has("error")){val ms=models(r);require(ms.map{it.getString("model")}==Config.presets.map{it.model});for((i,m) in ms.withIndex()){require(ints(m.getJSONArray("windows"))==Config.presets[i].windows);m.getString("structure");texts(m.getJSONArray("observed"));texts(m.getJSONArray("analysis"));val ts=trials(m);require(ts.map{it.getString("id")}==ObserverDesign.variants().map{it.first});for((j,t)in ts.withIndex()){val weights=t.getJSONArray("weights");require(List(weights.length()){weights.getDouble(it)}==ObserverDesign.variants()[j].second);for(field in listOf("hits","control")){val h=ints(t.getJSONArray(field));require(h.size==cats.size&&h.all{it in 0..10}&&h.sum()<=10)};val evidence=texts(t.getJSONArray("evidence"));require(evidence.size==if(t.getBoolean("complete"))10 else 0)}}};true}.getOrDefault(false)
            if(valid)dst.put(k,r)
        }
    }
    // A comparable cohort includes exactly the same completed rounds for all 52 trials.
    fun totals(records:List<JSONObject>,model:String,variant:String):Pair<List<Int>,List<Int>>{
        val valid=records.filter(::complete);if(valid.isEmpty())return emptyList<Int>() to emptyList()
        val k=valid.first().getJSONArray("categories").length();val h=IntArray(k);val b=IntArray(k)
        for(r in valid){val m=models(r).first{it.getString("model")==model};val t=trials(m).first{it.getString("id")==variant};val a=ints(t.getJSONArray("hits"));val c=ints(t.getJSONArray("control"));for(i in 0 until k){h[i]+=a[i];b[i]+=c[i]}}
        return h.toList() to b.toList()
    }

    private fun expectedCategories(game:String)=ObserverCore.categories
    private fun validateBase(game:String,r:JSONObject){val a=DrawArchive.parse(r.getString("baseCsv").lineSequence());require(a.size==50&&a.first().date.toString()==r.getString("baseFirst")&&a.last().date.toString()==r.getString("baseLast"));java.time.LocalDate.parse(r.getString("round"))}
    fun capture(root:JSONObject,old:List<Draw>,incoming:List<Draw>):Int= captureTo(old,incoming,{g,d->book(root).has(id(g,d))},{r->book(root).put(id(r.getString("game"),r.getString("round")),r)})
    fun captureTo(old:List<Draw>,incoming:List<Draw>,exists:(String,String)->Boolean,save:(JSONObject)->Unit):Int{
        val byDate=incoming.groupBy{it.date}
        var rolling=old.sortedBy{it.date}.map{d->(byDate[d.date]?:emptyList()).fold(d){a,b->DrawArchive.combine(a,b)}};require(rolling.size==50);var n=0
        val future=incoming.filter{it.date>rolling.last().date}.groupBy{it.date}.toSortedMap().values.map{group->group.fold(null as Draw?){a,b->DrawArchive.combine(a,b)}!!}
        for(d in future){val key=d.date.toString();if(!exists("DE",key)){val record=buildRecord("DE",key,rolling.first().date.toString(),rolling.last().date.toString(),DrawArchive.csv(rolling),ObserverCore.categories,d.balls.joinToString(" ")+" · SZ ${d.sz?:"?"}"){ObserverCore.evaluate(rolling,d)};save(record);n++};rolling=DrawArchive.merge(rolling,listOf(d))}
        return n
    }
    fun test(base:List<Draw>):String{
        val root=JSONObject();val r=Draw(DrawArchive.next(base.last().date),(1..6).toList(),0);capture(root,base,listOf(r));capture(root,base,listOf(r));val rec=records(root,"DE").single();require(complete(rec)){rec.optString("error","Test incomplet")};return "TEST SINTETIC · fără salvare\n4 modele × 13 configurații = 52\n520 selecții și 520 controale virtuale\nBază: 50; rezultat fictiv: 1 2 3 4 5 6 · SZ 0\nO singură înregistrare după două evaluări identice. Testul verifică funcționarea, nu performanța predictivă."
    }
}
