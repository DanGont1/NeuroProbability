package com.neuroprobability

import org.json.JSONObject

// Read-only adapter over the saved reports. Never generates or changes a selection.
internal class BalanceReader(private val store:ResearchStore,private val quotes:BalanceQuotes){
    data class Round(val game:String,val date:String,val kind:Int,val models:List<BalanceCore.Model>,val lines:List<BalanceCore.Line>,val source:String,val timing:String){
        val total get()=BalanceCore.combine(lines)
        val count get()=models.sumOf{it.count}
        val title get()=when(game){"lotto"->"LOTTO 6aus49";"euro"->"EuroJackpot";else->"KENO $kind"}
    }
    fun count(game:String):Int=when(game){"lotto"->lottoDates().size;"euro"->store.euro.count();"keno"->store.keno.count();else->error("Joc invalid")}
    private fun lottoDates()=store.forecasts().filter{it.has("result")}.map{it.getString("target")}.distinct().sortedDescending()
    fun page(game:String,offset:Int):List<String> = when(game){"lotto"->lottoDates().drop(offset).take(25);"euro"->store.euro.page(offset);"keno"->store.keno.page(offset);else->error("Joc invalid")}
    fun round(game:String,date:String,online:Boolean):Round {
        val models:List<BalanceCore.Model>;val main:List<Int>;val extra:List<Int>;val kind:Int;val timing:String
        when(game){
            "lotto"->{
                val fs=store.forecasts().filter{it.getString("target")==date&&it.has("result")};require(fs.isNotEmpty()){"Nu există rapoarte verificate"}
                val results=fs.map{it.getJSONObject("result")};require(results.all{it.getString("date")==date}){"Dată rezultat inconsistentă"}
                main=ints(results.first().getJSONArray("balls")).sorted();require(results.all{ints(it.getJSONArray("balls")).sorted()==main}){"Rezultate contradictorii"}
                val digits=results.mapNotNull(::szActual).distinct();require(digits.size<=1){"SZ contradictorie"};extra=digits;kind=0
                models=fs.sortedBy{it.getString("variant")}.map{f->val r=f.getJSONObject("result");val h=ints(r.getJSONArray("hist"));require(h.sum()==f.getJSONArray("tickets").length());val sz=r.optJSONArray("szHist")?.let(::ints);BalanceCore.Model(f.getString("variant"),h.sum(),BalanceCore.lottoCounts(h,sz))}
                val prospective=fs.count(::isProspective);timing="$prospective rapoarte prospective · ${fs.size-prospective} retrospective"
            }
            "euro"->{
                val r=store.euro.detail(date);require(r.getString("date")==date);val d=EuroCore.parse(r.getString("actual")).single();require(d.date.toString()==date);main=d.main;extra=d.extra;kind=0;timing=store.euro.planLabel(date)
                models=refModels(r){h->BalanceCore.euroCounts(h)}
            }
            "keno"->{
                val r=store.keno.detail(date);require(r.getString("date")==date);val d=KenoCore.parse(r.getString("actual")).single();require(d.date.toString()==date);main=d.balls;extra=emptyList();kind=r.getInt("kind");timing=store.keno.planLabel(date,r.getString("created"))
                models=refModels(r){h->BalanceCore.kenoCounts(kind,h)}
            }
            else->error("Joc invalid")
        }
        val q=if(game=="keno")BalanceCore.Quote(BalanceCore.kenoQuotes(kind),"WestLotto · grila KENO standard la 1 € (verificată 05.12.2026)") else quotes.get(game,date,main,extra,online)
        val lines=models.map{BalanceCore.compute(it,BalanceCore.stakes.getValue(game),q?.amounts?:emptyMap())}
        return Round(game,date,kind,models,lines,q?.source?:"Cote pe această dată indisponibile sau încă neconfirmate.",timing)
    }
    private fun refModels(r:JSONObject,counts:(List<Int>)->Map<String,Int>):List<BalanceCore.Model>{
        val ms=objects(r.getJSONArray("models"));require(ms.size==4&&ms.map{it.getString("id")}.distinct().size==4)
        return ms.map{m->val t=objects(m.getJSONArray("trials")).single{it.getString("id")=="REF"};val h=ints(t.getJSONArray("hits"));require(h.sum()==10);BalanceCore.Model(m.getString("id"),h.sum(),counts(h))}
    }
    // Stream round by round; keep only small monetary totals, never all Observer payloads.
    data class Acc(val title:String,var rounds:Int=0,var pending:Int=0,var cost:Long=0,var received:Long=0,var pendingCost:Long=0)
    fun cumulative(game:String):List<Acc>{
        val all=linkedMapOf<String,Acc>();var offset=0
        while(true){val dates=page(game,offset);if(dates.isEmpty())break
            for(date in dates){val r=round(game,date,false);val total=r.total;val a=all.getOrPut(r.title){Acc(r.title)};if(total.complete){a.rounds++;a.cost+=total.cost;a.received+=total.received}else{a.pending++;a.pendingCost+=total.cost}}
            offset+=dates.size;if(dates.size<25)break
        }
        return all.values.toList()
    }
}
