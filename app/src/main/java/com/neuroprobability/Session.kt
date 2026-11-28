package com.neuroprobability

/** Read-only analysis of recorded decisions, with no causal claims. */
object Session {
    fun remaining(lab:Lab,rows:List<Draw>)=rows.count{lab.lastDate==null || it.date>lab.lastDate}
    fun windows(game:Game, history:List<String>, extra:Boolean=false)=listOf(25,100,Int.MAX_VALUE).map{Audit.summarize(game,history,extra,it)}
    data class Failure(val name:String,val selected:Int,val distance:Int?)
    fun misses(game:Game,record:String,draw:Draw):List<Failure>{
        val parts=record.split('|');val pattern=Regex("([AE]\\d+):(\\d+)×")
        return parts.take(2).flatMap{part->pattern.findAll(part).map{m->val name=m.groupValues[1];val n=m.groupValues[2].toInt();val actual=if(name.startsWith("E"))draw.extra else draw.numbers;Failure(name,n,actual.minOfOrNull{kotlin.math.abs(it-n)})}.toList()}
    }
    fun status(lab:Lab,rows:List<Draw>):String {val left=remaining(lab,rows);return when{rows.isEmpty()->"Baza este goală";left==0->"Antrenament complet · blocat până la date noi";else->"$left extrageri neprocesate"}}
}

/** Deterministic subsets of recorded choices; never edits a pending decision. */
object RecordedSets {
    fun build(pool:List<Int>,count:Int,limit:Int,filtered:Boolean):List<List<Int>>{
        require(limit in 1..100 && count>0)
        val unique=pool.distinct();if(unique.size<count)return emptyList()
        val result=mutableListOf<List<Int>>();val indices=IntArray(count){it};var tested=0
        while(tested++<100000){val values=indices.map{unique[it]}.sorted();if(!filtered||ExperimentTools.patterns(values).isEmpty())result.add(values);if(result.size>=limit)break
            var i=count-1;while(i>=0&&indices[i]==unique.size-count+i)i--;if(i<0)break;indices[i]++;for(j in i+1 until count)indices[j]=indices[j-1]+1
        };return result
    }
}

/** Heuristic experiment controller, not an inference of causal improvement. */
object EvolutionController {
    enum class Action { HOLD, EXPAND, CONTRACT }
    data class Review(val action:Action,val reason:String)
    fun review(game:Game,history:List<String>,size:Int,since:Int):Review {
        if(size !in listOf(9,27,81)||since<100||history.size<100)return Review(Action.HOLD,"Cel puțin 100 evaluări în aceeași generație")
        val records=history.takeLast(100)
        val token=Regex("A(\\d+):\\d+([✓×])")
        val rounds=records.map{token.findAll(it.substringBefore('|')).associate{m->m.groupValues[1].toInt() to (m.groupValues[2]=="✓")}}
        if(rounds.any{it.keys!=(1..size).toSet()})return Review(Action.HOLD,"Date din generații diferite")
        fun rate(rows:List<Map<Int,Boolean>>,ids:IntRange)=rows.sumOf{r->ids.count{r[it]==true}}.toDouble()/(rows.size*ids.count())
        val base=game.drawn.toDouble()/game.size
        val earlier=rounds.take(50);val later=rounds.takeLast(50)
        if(size>9){val kept=1..size/3;val rest=(size/3+1)..size
            if(rate(earlier,rest)+0.02<rate(earlier,kept)&&rate(later,rest)+0.02<rate(later,kept))return Review(Action.CONTRACT,"Cohorta suplimentară sub nucleu cu >2 pp în ambele ferestre")}
        if(size<81&&rate(earlier,1..size)<base-0.01&&rate(later,1..size)<base-0.01)return Review(Action.EXPAND,"Două ferestre sub referință cu >1 pp")
        return Review(Action.HOLD,"Nicio condiție de schimbare îndeplinită")
    }
}
