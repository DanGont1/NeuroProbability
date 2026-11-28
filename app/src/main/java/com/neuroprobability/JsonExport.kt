package com.neuroprobability

import org.json.JSONObject
import org.json.JSONArray

/** Human-readable snapshot, independent from the binary restore format. */
object JsonExport {
    private fun array(values:Iterable<Any?>)=JSONArray().also{a->values.forEach{a.put(it)}}
    private fun agent(a:Agent,offset:Int)=JSONObject().apply{
        put("id",a.id);put("hits",a.hits);put("rounds",a.rounds);put("numberOffset",offset)
        put("weights",array(a.weights.asIterable()));put("strategy",array(a.strategy.asIterable()))
        put("edges",array(a.edges.map{array(it.asIterable())}));put("path",array(a.last?.path?.map{it+offset}.orEmpty()))
    }
    fun snapshot(game:Game,archive:Archive,simulation:Engine,simExtra:ExtraPool,history:Lab,live:Lab):String{
        fun mode(e:Engine,x:ExtraPool,l:Lab?)=JSONObject().apply{
            put("round",e.round);put("pending",e.pending);put("lastDraw",array(e.lastDraw.sorted()));put("main",array(e.agents.map{agent(it,0)}));put("extra",array(x.agents.map{agent(it,if(game==Game.LOTTO)-1 else 0)}));if(l!=null){put("lastDate",l.lastDate?.toString()?:JSONObject.NULL);put("target",l.target?.toString()?:JSONObject.NULL);put("history",array(l.history));put("decisionTraces",array(l.traces));put("pendingSets",array(l.pendingSets.map{array(it)}));put("setHistory",array(l.setHistory))}
        }
        return JSONObject().apply{put("schema",1);put("game",game.name);put("createdAt",java.time.Instant.now().toString());put("archiveHash",Research.digest(archive.draws));put("draws",array(archive.draws.map{d->JSONObject().put("date",d.date.toString()).put("main",array(d.numbers.sorted())).put("extra",array(d.extra.sorted()))}));put("simulation",mode(simulation,simExtra,null));put("historical",mode(history.engine,history.extra,history));put("live",mode(live.engine,live.extra,live))}.toString(2)
    }
}
