package com.neuroprobability

import org.json.JSONObject
import org.json.JSONArray

/** Human-readable snapshot, independent from the binary restore format. */
object JsonExport {
    private fun array(values:Iterable<Any?>)=JSONArray().also{a->values.forEach{a.put(it)}}
    private fun agent(a:Agent,offset:Int)=JSONObject().apply{
        put("id",a.id);put("stableId",a.stableId);put("recent25",array(listOf(a.window(25).first,a.window(25).second)));put("recent100",array(listOf(a.window(100).first,a.window(100).second)));put("hits",a.hits);put("rounds",a.rounds);put("numberOffset",offset)
        put("weights",array(a.weights.asIterable()));put("strategy",array(a.strategy.asIterable()))
        put("edges",array(a.edges.map{array(it.asIterable())}));put("path",array(a.last?.path?.map{it+offset}.orEmpty()))
    }
    fun snapshot(game:Game,archive:Archive,simulation:Engine,simExtra:ExtraPool,history:Lab,live:Lab,simDraw:Set<Int>):String{
        fun mode(e:Engine,x:ExtraPool,l:Lab?)=JSONObject().apply{
            put("collectiveRounds",e.collective.rounds);put("collectiveMessages",array(e.collective.messages));put("credits",array(e.agents.map{a->JSONObject().put("stableId",a.stableId).put("NC",e.collective.member(a).credit)}));put("round",e.round);put("pending",e.pending);put("lastDraw",array(e.lastDraw.sorted()));put("main",array(e.agents.map{agent(it,0)}));put("extra",array(x.agents.map{agent(it,if(game==Game.LOTTO)-1 else 0)}));if(l!=null){put("lastDate",l.lastDate?.toString()?:JSONObject.NULL);put("target",l.target?.toString()?:JSONObject.NULL);put("history",array(l.history));put("decisionTraces",array(l.traces));put("pendingSets",array(l.pendingSets.map{array(it)}));put("pendingExtraSets",array(l.pendingExtraSets.map{array(it)}));put("pendingMapScores",array(l.pendingMapScores));put("setHistory",array(l.setHistory))}
        }
        return JSONObject().apply{put("schema",2);put("game",game.name);put("createdAt",java.time.Instant.now().toString());put("archiveHash",Research.digest(archive.draws));put("draws",array(archive.draws.map{d->JSONObject().put("date",d.date.toString()).put("main",array(d.numbers.sorted())).put("extra",array(d.extra.sorted()))}));put("simulation",mode(simulation,simExtra,null));put("historical",mode(history.engine,history.extra,history));put("live",mode(live.engine,live.extra,live));put("recovery",JSONObject().apply{PortableState.capture(game,archive,simulation,simExtra,simDraw,history,live).forEach{(name,entry)->put(name,JSONObject().put("sha256",entry.sha256).put("base64",java.util.Base64.getEncoder().encodeToString(entry.bytes)))}})}.toString()
    }
    fun restore(game:Game,raw:String):Map<String,ByteArray>{
        val doc=JSONObject(raw);require(doc.getInt("schema")==2&&doc.getString("game")==game.name){"JSON incompatibil sau alt joc"}
        val recovery=doc.getJSONObject("recovery");val names=recovery.keys().asSequence().toSet();require(names==PortableState.names(game))
        val entries=names.associateWith{name->val obj=recovery.getJSONObject(name);PortableState.Entry(java.util.Base64.getDecoder().decode(obj.getString("base64")),obj.getString("sha256"))}
        val result=PortableState.validate(game,entries)
        val a=Archive(game);a.merge(a.parse(result.getValue("draws-${game.name}.csv").toString(Charsets.UTF_8)));require(Research.digest(a.draws)==doc.getString("archiveHash")){"Amprentă arhivă neconformă"}
        return result
    }
}
