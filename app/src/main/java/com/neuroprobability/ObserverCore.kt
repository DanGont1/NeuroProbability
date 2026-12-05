package com.neuroprobability

// Observer V1: fixed retrospective experiment, independent of production selection.
// The result is only supplied to the evaluator; the engine always sees the previous 50 rows.
internal data class ObserverTrial(val id:String,val weights:List<Double>,val hits:List<Int>,val control:List<Int>,val evidence:List<String>,val complete:Boolean)
internal data class ObserverModel(val model:String,val windows:List<Int>,val observed:List<String>,val structure:String,val analysis:List<String>,val trials:List<ObserverTrial>)
internal object ObserverDesign {
    const val VERSION="OBS-01"
    val terms=listOf("Mișcare imediată","Traiectorie 5 runde","Consens ferestre","Persistență fierbinte","Stabilitate zonă","Ascensiune rece")
    fun variants():List<Pair<String,List<Double>>> = listOf("REF" to List(6){1.0}) + (0..5).flatMap{i->listOf(0.5,1.5).map{w->"M${i+1}=$w" to List(6){j->if(j==i)w else 1.0}}}
    fun z(zone:Int)=listOf("F","C","R").getOrElse(zone){"?"}
    fun shape(zones:List<Int>)=(0..2).joinToString(" · "){z->"${zones.count{it==z}}${ObserverDesign.z(z)}"}
    fun description(id:String):String=if(id=="REF")"Referință · toți 1.0" else {val i=id.substringBefore('=').removePrefix("M").toIntOrNull();if(i!=null&&i in 1..6)"${terms[i-1]} · ${id.substringAfter('=')}" else id}
}

internal object ObserverCore {
    val categories=listOf("2+SZ","3 fără SZ","3+SZ","4 fără SZ","4+SZ","5 fără SZ","5+SZ","6 fără SZ","6+SZ")
    fun category(h:Int,sz:Boolean):Int?=when(h){2->if(sz)0 else null;3->if(sz)2 else 1;4->if(sz)4 else 3;5->if(sz)6 else 5;6->if(sz)8 else 7;else->null}
    fun evaluate(base:List<Draw>,result:Draw):List<ObserverModel>{
        require(base.size==50&&base.zipWithNext().all{(a,b)->DrawArchive.next(a.date)==b.date}&&DrawArchive.next(base.last().date)==result.date){"Observer: baza anterioară de 50 nu este continuă"}
        require(result.sz!=null&&base.all{it.sz!=null}){"Observer: date SZ incomplete"}
        val seed=(20261203L+result.date.toEpochDay()*811L) and 0xffffffffL
        return Config.presets.map{preset->
            val info=RankEngine.analyze(base,preset);val by=info.associateBy{it.number};val zones=by.mapValues{it.value.zone};val szInfo=SzEngine.analyze(base,preset.windows).associateBy{it.digit}
            val actual=result.balls.map{n->val a=by.getValue(n);"$n (${ObserverDesign.z(a.zone)}) · rang ${a.rank} · Δ1 ${a.velocity} · Δ5 ${a.trajectory} · F ${a.frequency.joinToString("/")}"}+"SZ ${result.sz} (${ObserverDesign.z(szInfo.getValue(result.sz).zone)})"
            val analysis=info.map{a->"${a.number} (${ObserverDesign.z(a.zone)}) · rang ${a.rank} · Δ1 ${a.velocity} · Δ5 ${a.trajectory} · F ${a.frequency.joinToString("/")} · scor ${a.score}"}+szInfo.values.map{a->"SZ ${a.digit} (${ObserverDesign.z(a.zone)}) · rang ${a.rank} · Δ5 ${a.delta5} · F ${a.frequencies.joinToString("/")}"}
            val trials=ObserverDesign.variants().map{(id,w)->
                val c=preset.copy(weights=w);val a=RankEngine.analyze(base,c)
                val chosen=RankEngine.select(a,c,seed).map{it.balls};val random=RankEngine.select(a,c,seed,true).map{it.balls}
                if(chosen.size!=c.count||random.size!=c.count)ObserverTrial(id,w,List(categories.size){0},List(categories.size){0},emptyList(),false) else {
                    val plan=SzEngine.plan(base,c,chosen,zones,result.date,seed,3)
                    fun tally(ts:List<List<Int>>,szs:List<Int>):List<Int>{val h=IntArray(categories.size);for(i in ts.indices)category(ts[i].count{it in result.balls},szs[i]==result.sz)?.let{h[it]++};return h.toList()}
                    val evidence=chosen.mapIndexed{i,t->val s=plan.choices[i].digit;val h=t.count{it in result.balls};val matched=s==result.sz;val cat=category(h,matched);val nums=t.joinToString(" "){n->"$n(${ObserverDesign.z(zones.getValue(n))})${if(n in result.balls)"*" else ""}"};"$nums · SZ $s(${ObserverDesign.z(szInfo.getValue(s).zone)})${if(matched)"*" else ""} · ${ObserverDesign.shape(t.map{zones.getValue(it)})} · $h/6 · ${cat?.let{categories[it]}?:"fără categorie"}"}
                    ObserverTrial(id,w,tally(chosen,plan.choices.map{it.digit}),tally(random,plan.control),evidence,true)
                }
            }
            ObserverModel(preset.model,preset.windows,actual,ObserverDesign.shape(result.balls.map{zones.getValue(it)}),analysis,trials)
        }
    }
}
